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

internal class StampOutbox(
    private val records: SharedPreferences,
    private val encrypted: SharedPreferences,
) {
    fun pending(owner: String) = JSONArray(encrypted.getString("pending:$owner", "[]")).rows()
    fun confirmed(owner: String) = JSONArray(records.getString("stamps:$owner", "[]")).rows()
    fun proof(owner: String, name: String) = encrypted.getString("proof:$owner:$name", null)?.let(::JSONObject)

    fun enqueue(owner: String, proof: JSONObject, date: String) {
        val name = proof.getString("mountain")
        val row = JSONObject().put("mountain", name).put("date", date)
        val rows = pending(owner).filterNot { it.s("mountain") == name } + row
        check(encrypted.edit().putString("proof:$owner:$name", proof.toString())
            .putString("pending:$owner", JSONArray(rows).toString()).commit())
    }

    suspend fun deliver(owner: String, name: String, upload: suspend (JSONObject) -> JSONObject) {
        if (pending(owner).none { it.s("mountain") == name && !it.optBoolean("rejected") }) return
        val queued = requireNotNull(proof(owner, name))
        val saved = try {
            upload(queued)
        } catch (_: VisitRejected) {
            val rows = pending(owner)
            rows.find { it.s("mountain") == name }?.put("rejected", true)
            val editor = encrypted.edit().putString("pending:$owner", JSONArray(rows).toString())
            if (queued.has("photo")) editor.putString("proof:$owner:$name", JSONObject().put("photo", queued.getString("photo")).toString())
            else editor.remove("proof:$owner:$name")
            check(editor.commit())
            return
        }
        check(saved.getString("mountain") == name && saved.getString("date").isNotBlank())
        val done = confirmed(owner).filterNot { it.s("mountain") == name } + saved
        check(records.edit().putString("stamps:$owner", JSONArray(done).toString()).commit())
        val remaining = pending(owner).filterNot { it.s("mountain") == name }
        check(encrypted.edit().remove("proof:$owner:$name")
            .putString("pending:$owner", JSONArray(remaining).toString()).commit())
    }

    fun needsSignIn(owner: String, name: String) {
        val rows = pending(owner)
        val row = rows.find { it.s("mountain") == name } ?: return
        row.put("needsSignIn", true)
        check(encrypted.edit().putString("pending:$owner", JSONArray(rows).toString()).commit())
    }

    fun clear(owner: String) {
        val editor = encrypted.edit().remove("pending:$owner")
        pending(owner).forEach { editor.remove("proof:$owner:" + it.s("mountain")) }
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

    fun schedule(owner: String, name: String, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP): Operation {
        val request = OneTimeWorkRequestBuilder<VisitUploadWorker>()
            .setInputData(workDataOf("owner" to owner, "mountain" to name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        return WorkManager.getInstance(app).enqueueUniqueWork("stamp:$owner:$name", policy, request)
    }

    fun resume(owner: String, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        outbox.pending(owner).filterNot { it.optBoolean("rejected") }.forEach { schedule(owner, it.s("mountain"), policy) }
    }


}

class VisitUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val sync = (applicationContext as TrailApplication).uploads
        val owner = inputData.getString("owner") ?: return@withContext Result.failure()
        val name = inputData.getString("mountain") ?: return@withContext Result.failure()
        sync.lock.withLock {
            if (sync.owner != owner) return@withLock Result.success()
            try {
                sync.outbox.deliver(owner, name) { proof ->
                    Cloud.uploadVisit(sync.token(), proof)
                }
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpFailure) {
                if (e.status in setOf(400, 401, 403)) {
                    sync.outbox.needsSignIn(owner, name)
                    Result.success()
                } else Result.retry()
            } catch (e: Exception) {
                Result.retry()
            }
        }
    }
}
