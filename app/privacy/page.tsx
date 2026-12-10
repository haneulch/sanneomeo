// Google Play 등록 요건인 개인정보처리방침. 정적 페이지 (ko + en).
export const metadata = { title: "개인정보처리방침 · 산너머" };

export default function PrivacyPage() {
  return (
    <main style={{ maxWidth: 640, margin: "0 auto", padding: "32px 20px", lineHeight: 1.7 }}>
      <h1>개인정보처리방침</h1>
      <p>최종 수정: 2026-12-09</p>

      <h2>수집하는 정보</h2>
      <ul>
        <li><b>Google 로그인(선택)</b>: 이메일, 이름. 스탬프를 계정에 보존하는 용도로만 사용합니다.</li>
        <li><b>등산 스탬프 기록</b>: 방문한 산 이름과 방문일, 방문별로 직접 추가한 한 줄 메모와 사진.</li>
        <li><b>위치 정보</b>: 거리순 정렬과 방문 확인에 사용합니다. Android에서 로그인 후 스탬프를 요청하면 좌표, 측정 시간, 오차와 공급자·모의 위치 여부를 산너머 서버로 보내 검증합니다. 전송 전에는 방문 인증 정보와 첨부 사진을 기기에 암호화해 보관하고, 연결이 복구되면 같은 계정으로 전송합니다. 동기화가 끝나면 기기의 대기 기록을 삭제합니다. 서버 스탬프에는 산 이름과 방문일을 보관합니다.</li>
      </ul>

      <h2>Android 앱</h2>
      <p>게스트의 취향, 스탬프와 선택적으로 촬영한 사진은 기기 앱 저장소에 보관합니다.
        로그인하면 언어와 산행 취향을 동기화하고, 계정으로 받은 스탬프와 사진을 산너머 전용
        Supabase에 보관합니다. 게스트 방문은 계정으로 전송하지 않습니다.
        패스포트 이미지는 직접 선택한 앱이나 위치로 공유·저장됩니다.</p>

      <h2>Android 앱의 광고</h2>
      <p>2.1부터 패스포트 화면에 Google AdMob 전면 광고가 표시될 수 있습니다.
        Google은 광고 제공, 측정 및 부정 사용 방지를 위해 IP 주소, 기기 식별자(광고 ID 등),
        앱·광고 상호작용 및 진단 정보를 처리할 수 있습니다. IP 주소로 대략적인 지역을 추정할 수 있으며 산행을 위해 허용한
        위치 권한은 광고에 사용하지 않습니다. 해당 지역에서 필요한 경우 패스포트의 ‘광고 개인정보 설정’에서
        선택을 변경할 수 있습니다. <a href="https://policies.google.com/technologies/partner-sites">Google의 데이터 사용 안내</a></p>

      <h2>보관과 보호</h2>
      <p>계정·스탬프 데이터는 Supabase(암호화 전송·저장)에 보관하며, 제3자에게 판매·제공하지 않습니다.</p>

      <h2>삭제</h2>
      <p>Android에서는 패스포트의 ‘계정 삭제’에서 계정, 취향, 스탬프와 사진을 삭제할 수 있습니다. 앱 밖에서는 <a href="/account-deletion">계정 및 데이터 삭제 요청</a>을 이용하세요.</p>

      <h2>문의</h2>
      <p>
        <a href="https://github.com/haneulch/sanneomeo/issues">github.com/haneulch/sanneomeo/issues</a>
      </p>

      <hr style={{ margin: "32px 0" }} />

      <h1>Privacy Policy</h1>
      <p>Last updated: 2026-12-09</p>

      <h2>What we collect</h2>
      <ul>
        <li><b>Google sign-in (optional)</b>: email and name, used only to keep your stamps on your account.</li>
        <li><b>Hiking stamps</b>: the mountain and date of each visit, plus any note or photo you choose to add.</li>
        <li><b>Location</b>: used for distance sorting and visit verification. When a signed-in Android user requests a stamp, the app sends coordinates, measurement time, accuracy, provider and mock-location status to the SanNeomeo server for verification. Before upload, verification data and any attached photo are encrypted on the device. The app uploads pending visits under the same account when connected, then removes the local pending record. The server stamp stores the mountain and visit date.</li>
      </ul>

      <h2>Android app</h2>
      <p>Guest preferences, stamps and optional camera photos stay in app storage. After sign-in,
        language and hiking preferences sync to SanNeomeo’s Supabase project. Stamps and optional photos
        collected while signed in are stored with your account. Exported passport images are shared or
        saved to your chosen destination.</p>

      <h2>Advertising in the Android app</h2>
      <p>From version 2.1, the passport may show Google AdMob interstitial ads.
        Google may process IP addresses, device identifiers such as the advertising ID, app and ad
        interactions, and diagnostics for advertising, measurement and fraud prevention. Google may estimate approximate location from an IP address. The ad SDK
        does not use the location permission granted for hiking. Where applicable, you
        can change your choices under Ad privacy options in the passport.
        See <a href="https://policies.google.com/technologies/partner-sites">how Google uses data</a>.</p>

      <h2>Storage & protection</h2>
      <p>Account and stamp data are stored in Supabase (encrypted in transit and at rest) and are never sold or shared with third parties.</p>

      <h2>Deletion</h2>
      <p>Choose Delete account in the Android passport to delete your account, preferences, stamps and photos. You can also <a href="/account-deletion">request deletion without the app</a>.</p>

      <h2>Contact</h2>
      <p>
        <a href="https://github.com/haneulch/sanneomeo/issues">github.com/haneulch/sanneomeo/issues</a>
      </p>
    </main>
  );
}
