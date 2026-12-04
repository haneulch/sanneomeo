# 산너머 Android

Kotlin과 Jetpack Compose로 만든 `today.devlab.sanneomeo` 앱이다. 저장소 루트에서 `npm ci`를 실행하면 Android 빌드가 웹의 네 가지 언어 번역, 산 목록, 사찰 및 계절 추천 데이터를 앱 자산으로 생성한다.

## 빌드

Android SDK 36과 JDK 17 이상에서 실행한다.

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:bundleRelease
```

환경변수 또는 Git에서 제외되는 `android/local.properties`에 다음 값을 설정한다.

| 설정 | 용도 |
|---|---|
| SANNEOMEO_SUPABASE_URL, SANNEOMEO_PUBLIC_KEY | 산너머 프로젝트 HTTPS URL과 publishable 또는 anon 키. 둘 다 비우면 내장 목록과 게스트 기록을 사용한다. |
| SANNEOMEO_VERSION_CODE | Play의 최고 버전 코드보다 큰 정수 |
| SANNEOMEO_STORE_FILE, SANNEOMEO_KEY_ALIAS | 업로드 키스토어 절대경로와 별칭 |
| SANNEOMEO_STORE_PASSWORD_FILE 또는 SANNEOMEO_STORE_PASSWORD | 로컬 서명용 비밀번호 파일 또는 비밀번호 |
| SANNEOMEO_KEY_PASSWORD | 키 비밀번호가 저장소 비밀번호와 다를 때 지정 |

## 서버 연결

Google 웹 OAuth 클라이언트의 승인된 리디렉션 URI에 산너머 Supabase의 `/auth/v1/callback` HTTPS 주소를 등록한다. Supabase의 Google 공급자에 클라이언트를 연결하고 Redirect URLs에 `today.devlab.sanneomeo://auth/callback`을 추가한다.

전용 프로젝트에 private Storage 버킷 `sanneomeo-verified`가 필요하다. 이 버킷을 클라이언트에 노출하는 Storage 정책이 없어야 한다. Edge는 Supabase Auth에서 확인한 사용자 ID로 서버 전용 Storage 경로를 결정한다. 운영에서 계정을 삭제하면 해당 경로의 파일과 Auth 계정을 삭제한다. 취향은 Auth user_metadata에 저장한다.

Edge에 `DATA_GO_KR_KEY`를 등록하고, publishable 키를 사용할 때는 `SANNEOMEO_PUBLIC_KEY`도 등록한다. 런타임에서 프로젝트의 `SUPABASE_SERVICE_ROLE_KEY`를 사용할 수 있어야 한다. 저장소 루트에서 실행한다.

```sh
npm run build:edge
node --test serverless/edge.test.mjs
supabase functions deploy sanneomeo --project-ref <산너머-project-ref>
```

실서비스 점검 시 `mountains`의 `source`가 `live`인지 확인한다. 공공데이터 조회 실패 시 `static`과 내장 산 목록을 반환한다. 로그인 복귀, 새 설치에서 계정 기록 복원, 계정 간 분리와 실제 현장 GPS 적립은 각각 확인한다. Android는 최근 60초 이내 전경 GPS 관측값에 대해 모의 위치 여부, 오차 100m 이내, 오차를 포함한 산 등록 좌표 반경 5km를 검사한다. 서버는 앱이 보낸 측정값을 다시 검사하며, 위치 좌표를 스탬프에 저장하지 않는다.
