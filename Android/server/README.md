# 친구와 산책 공유

History 상단의 친구 버튼에서 기기 프로필을 만들고 친구 한 명에게 초대 코드를 보냅니다. 상대가 코드를 입력해 수락하면 양쪽의 친구 목록에 표시됩니다. 코드는 10분 동안 한 번 사용할 수 있습니다. 새 코드를 발급하면 이전 코드가 만료됩니다.

History의 기록 카드에서 공유 버튼을 누르고 받을 친구를 고릅니다. 친구 목록의 **공유 기록 보기**에서 보낸 기록과 받은 기록을 열 수 있습니다. 보낸 사람은 개별 공유를 해제할 수 있습니다. 친구 연결을 해제하면 양방향의 공유 기록과 위치가 함께 해제됩니다.

산책 화면의 **친구 위치**에서 이번 산책 동안 내 위치를 받을 친구 한 명을 선택합니다. 양쪽이 서로를 선택하면 서로의 위치를 볼 수 있습니다. 친구 이름을 누르면 지도 카메라가 이동합니다. 일시정지, 산책 종료, 공유 중지 후에는 다시 직접 켜야 합니다.

## 로컬 실행

저장소 루트에서 Python 3.9 이상으로 실행합니다. 서버는 SQLite 파일을 만들고 기본적으로 루프백 주소에서 대기합니다.

```sh
python3 -m server.walk_sharing.api
```

디버그 앱의 기본 서버 주소는 `http://127.0.0.1:8787`입니다. 개발 컴퓨터에 연결된 각 Android 기기에 다음 포트 연결을 적용하면 두 기기가 같은 서버를 사용합니다.

```sh
adb -s DEVICE_SERIAL reverse tcp:8787 tcp:8787
```

서로 다른 네트워크에서 사용할 때는 서버 앞에 HTTPS 역방향 프록시를 두고 `local.properties`의 `walkSharing.baseUrl` 또는 빌드 환경 변수 `WALK_SHARING_BASE_URL`에 공개 HTTPS 주소를 지정한 뒤 앱을 빌드합니다. 주소에는 서버가 제공되는 기본 경로까지만 넣습니다. 프록시는 동시 요청과 20초 동안 열려 있는 조회 요청을 지원해야 합니다. 서버 옵션 `--host`, `--port`, `--db`로 수신 주소와 영구 저장소 경로를 지정할 수 있습니다.

## API

모든 경로의 접두사는 `/v1`입니다. 앱이 최초 등록 때 암호학적 난수 32바이트를 패딩 없는 Base64url로 인코딩한 뒤, 모든 요청의 `Authorization: Bearer <token>` 헤더에 넣습니다. 기기는 서버별 토큰을 앱의 백업 제외 디렉터리에 보관합니다. 서버는 토큰의 SHA-256 해시로 사용자를 식별합니다. 같은 토큰으로 프로필 생성을 재시도하면 같은 프로필을 반환합니다. 앱 데이터 삭제 또는 재설치 시 새 프로필로 친구를 다시 연결합니다.

| 메서드와 경로 | 요청과 결과 |
| --- | --- |
| `POST /profiles` | `{"name":"별"}`로 등록하고 `id`, `name`을 받습니다. |
| `POST /invites` · `POST /invites/accept` | 발급 응답은 `code`, `expiresAt`입니다. 수락 본문은 `{"code":"…"}`입니다. |
| `GET /friends` · `DELETE /friends/{friendId}` | 내 친구 목록을 조회하거나 선택한 연결과 그 공유를 해제합니다. |
| `PUT /friends/{friendId}/walks/sent/{recordId}` | `timestamp`, `meters`, `seconds`, `points`를 저장합니다. 같은 기록을 다시 보내면 해당 친구의 사본을 갱신합니다. |
| `GET /friends/{friendId}/walks` | 양방향의 요약 목록을 최신순으로 받습니다. `ownerId`로 보낸 사람을 구분합니다. |
| `GET /friends/{friendId}/walks/{sent 또는 received}/{recordId}` | 선택한 기록의 요약과 경로를 받습니다. |
| `DELETE /friends/{friendId}/walks/sent/{recordId}` | 내가 보낸 기록의 공유를 해제합니다. |
| `POST /friends/{friendId}/live` | 새 위치 공유를 열고 `session`을 받습니다. 이전 송신 세션은 종료됩니다. |
| `PUT /live/{session}` · `DELETE /live/{session}` | `{"lat":37.5,"lng":127.0,"recordedAt":…}`으로 갱신하거나 세션을 종료합니다. |
| `GET /live` · `GET /live?since={cursor}` | 나에게 공유 중인 위치와 `cursor`, `serverTime`을 받습니다. 같은 커서로 재조회하면 위치 변경·중지·만료 시 또는 최대 20초 후 응답합니다. |

기록 시각과 GPS 측정 시각은 Unix 밀리초입니다. `points`는 이동 순서대로 정렬한 `[위도, 경도]` 배열입니다. 앱은 8,192점을 넘는 경로의 양 끝점을 보존해 균등하게 줄입니다. 서버에 전송하는 기록 필드는 위 표의 네 가지입니다. 로컬 기록을 편집한 뒤 같은 친구에게 다시 보내면 공유본에 반영됩니다.

송신 앱은 3초 간격으로 새 GPS 측정값을 확인합니다. 서버는 최신 위치 한 점을 제공하며 오래된 순서의 갱신을 무시합니다. 연결이 끊겨도 마지막 위치는 측정 후 최대 45초 동안만 조회할 수 있습니다. 수신 앱도 서버가 알려 준 유효 시간에 맞춰 마커를 지웁니다.

성공한 변경은 본문 없는 `204`를, 초대와 세션 생성은 `201`을 반환합니다. 오류 본문은 `{"message":"…"}`입니다. 잘못된 입력은 `400`, 인증 오류는 `401`, 접근할 수 없는 친구·기록·세션은 `404`, 사용했거나 만료된 초대는 `410`, 오래된 GPS 측정값은 `422`입니다.

## 검증

```sh
python3 -m unittest -v server.walk_sharing.test_api
./gradlew :app:testDebugUnitTest
```

Android 통합 테스트는 기기에서 두 개의 독립된 프로필과 합성 좌표를 사용합니다. 테스트용 데이터베이스로 로컬 서버를 실행하고 위의 ADB 포트 연결을 적용한 뒤 실행합니다.

```sh
./gradlew :app:connectedDebugAndroidTest -PisolatedRefactorTests=true \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.chatagent.feature.sharing.FriendSharingFlowTest \
  -Pandroid.testInstrumentationRunnerArguments.walkSharingTestUrl=http://127.0.0.1:8787
```
