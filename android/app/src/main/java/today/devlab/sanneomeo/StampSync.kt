package today.devlab.sanneomeo

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.visitKey() = s("visitId").ifBlank { getString("mountain") }

internal class StampOutbox(
    private val records: SharedPreferences,
    private val encrypted: SharedPreferences,
) {
    fun pending(owner: String) = JSONArray(encrypted.getString("pending:$owner", "[]")).rows()
    fun confirmed(owner: String) = JSONArray(records.getString("stamps:$owner", "[]")).rows()
    fun proof(owner: String, name: String) = encrypted.getString("proof:$owner:$name", null)?.let(::JSONObject)

    fun enqueue(owner: String, proof: JSONObject, date: String) {
        val key = proof.visitKey()
        val row = JSONObject().put("mountain", proof.getString("mountain")).put("date", date)
        if (proof.has("visitId")) row.put("visitId", key).put("note", proof.s("note"))
        val rows = pending(owner).filterNot { it.visitKey() == key } + row
        check(encrypted.edit().putString("proof:$owner:$key", proof.toString())
            .putString("pending:$owner", JSONArray(rows).toString()).commit())
    }

    suspend fun deliver(owner: String, key: String, upload: suspend (JSONObject) -> JSONObject) {
        if (pending(owner).none { it.visitKey() == key && !it.optBoolean("rejected") }) return
        val queued = requireNotNull(proof(owner, key))
        val saved = try {
            upload(queued)
        } catch (_: VisitRejected) {
            val rows = pending(owner)
            rows.find { it.visitKey() == key }?.put("rejected", true)
            val editor = encrypted.edit().putString("pending:$owner", JSONArray(rows).toString())
            if (queued.has("photo")) editor.putString("proof:$owner:$key", JSONObject().put("photo", queued.getString("photo")).toString())
            else editor.remove("proof:$owner:$key")
            check(editor.commit())
            return
        }
        check(saved.getString("mountain") == queued.getString("mountain") && saved.visitKey() == key && saved.getString("date").isNotBlank())
        if (queued.has("note")) saved.put("note", queued.s("note")).put("hasPhoto", queued.has("photo"))
        val done = confirmed(owner).filterNot { it.visitKey() == key } + saved
        check(records.edit().putString("stamps:$owner", JSONArray(done).toString()).commit())
        val remaining = pending(owner).filterNot { it.visitKey() == key }
        check(encrypted.edit().remove("proof:$owner:$key")
            .putString("pending:$owner", JSONArray(remaining).toString()).commit())
    }

    fun needsSignIn(owner: String, key: String) {
        val rows = pending(owner)
        val row = rows.find { it.visitKey() == key } ?: return
        row.put("needsSignIn", true)
        check(encrypted.edit().putString("pending:$owner", JSONArray(rows).toString()).commit())
    }

    fun clear(owner: String) {
        val editor = encrypted.edit().remove("pending:$owner")
        pending(owner).forEach { editor.remove("proof:$owner:" + it.visitKey()) }
        check(editor.commit())
    }
}

class TrailApplication : Application() {
    internal val uploads by lazy { StampSync(this) }
}

@Suppress("DEPRECATION")
internal class StampSync(private val app: Application) {
    val records = app.getSharedPreferences("trail", Context.MODE_PRIVATE)
    val secure = EncryptedSharedPreferences.create(app, "account",
        MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    val lock = Mutex()
    val outbox = StampOutbox(records, secure)
    @Volatile var session = secure.getString("session", null)?.let(::JSONObject)
        private set
    val owner get() = session?.getJSONObject("user")?.getString("id")

    fun setSession(value: JSONObject?) {
        if (value != null) {
            require(value.getJSONObject("user").getString("id").isNotBlank() && value.getString("access_token").isNotBlank())
            value.put("renewAt", System.currentTimeMillis() + (value.optLong("expires_in", 3600) - 60) * 1000)
        }
        val editor = secure.edit()
        if (value == null) editor.remove("session") else editor.putString("session", value.toString())
        check(editor.commit())
        session = value
    }

    suspend fun token(): String {
        val current = requireNotNull(session)
        if (System.currentTimeMillis() < current.optLong("renewAt")) return current.getString("access_token")
        val refreshed = Cloud.request("/auth/v1/token?grant_type=refresh_token", "POST",
            JSONObject().put("refresh_token", current.getString("refresh_token")))
        check(refreshed.getJSONObject("user").getString("id") == owner)
        setSession(refreshed)
        return refreshed.getString("access_token")
    }

    fun schedule(owner: String, key: String, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP): Operation {
        val request = OneTimeWorkRequestBuilder<VisitUploadWorker>()
            .setInputData(workDataOf("owner" to owner, "visitKey" to key))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        return WorkManager.getInstance(app).enqueueUniqueWork("stamp:$owner:$key", policy, request)
    }

    fun resume(owner: String, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        outbox.pending(owner).filterNot { it.optBoolean("rejected") }.forEach { schedule(owner, it.visitKey(), policy) }
    }


}

class VisitUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sync = (applicationContext as TrailApplication).uploads
        val owner = inputData.getString("owner") ?: return@withContext Result.failure()
        val key = inputData.getString("visitKey") ?: inputData.getString("mountain") ?: return@withContext Result.failure()
        sync.lock.withLock {
            if (sync.owner != owner) return@withLock Result.success()
            try {
                sync.outbox.deliver(owner, key) { proof ->
                    Cloud.uploadVisit(sync.token(), proof)
                }
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpFailure) {
                if (e.status in setOf(400, 401, 403)) {
                    sync.outbox.needsSignIn(owner, key)
                    Result.success()
                } else Result.retry()
            } catch (e: Exception) {
                Result.retry()
            }
        }
    }
}
