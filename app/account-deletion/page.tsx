export default function AccountDeletion() {
  return (
    <main lang="ko" style={{ maxWidth: 680, padding: "40px 24px", lineHeight: 1.75 }}>
      <h1>산너머 계정 및 데이터 삭제</h1>
      <p>산너머 Android 앱에서 삭제하려는 Google 계정으로 로그인한 뒤 패스포트에서
        ‘계정 삭제’를 선택하고 확인하세요. 산너머 계정, 등산 취향, 계정에 저장한 방문 스탬프와
        사진이 영구 삭제됩니다.</p>
      <p>앱을 사용할 수 없으면 해당 계정의 이메일 주소에서 스토어 지원 이메일로 산너머 계정 삭제를
        요청할 수 있습니다. 비밀번호나 인증 코드는 보내지 마세요.</p>
      <p><a href="mailto:news.byte.everyday@gmail.com?subject=SanNeomeo%20account%20deletion">
        news.byte.everyday@gmail.com</a></p>
      <p>게스트 기록은 기기의 앱 설정에서 ‘저장공간 → 데이터 삭제’로 지울 수 있습니다.
        이전에 별도로 저장하거나 공유한 이미지는 해당 위치에서 직접 삭제할 수 있습니다.</p>
      <h2>Request deletion without the app</h2>
      <p>Send a SanNeomeo account deletion request from the email address associated with your account
        to the support address above. Account deletion removes your hiking preferences, visited mountains
        and stamp photos from your SanNeomeo account.</p>
    </main>
  );
}
