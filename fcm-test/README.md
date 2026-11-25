# FCM AndroidConfigV2 테스트 케이스

REST 레퍼런스: https://firebase.google.com/docs/reference/fcm/rest/v1/projects.messages#AndroidConfigV2

## 사용법

```powershell
# 케이스 목록
.\fcm-test\send-fcm.ps1 -List

# 전송 (AccessToken은 gcloud 로그인 상태면 자동 획득, 아니면 -AccessToken으로 전달)
.\fcm-test\send-fcm.ps1 -Case b2_mutable_true -Token "<디바이스 토큰>" -AccessToken "<OAuth토큰>"

# 케이스 파일의 __TOKEN__ 자리가 실제 토큰으로 치환되어 전송됨
```

## 관찰 방법 (모든 케이스 공통)

1. **HTTP 응답**: 200 + `name`(message_id) / 400이면 에러 본문 확인
2. **logcat**:
   - `onNotificationReceivedV2` / `onBackgroundSyncReceivedV2` → v2 경로
   - `!! v1 onMessageReceivedV2 fallback 호출됨` → v1 번역 경로
3. **알림 식별**: 알림 채널로 구별
   - `HT-HOME-INTEGRATED-NOTI` → 앱이 반환한 NotificationResponse (앱 렌더)
   - `fcm_fallback_notification_channel` → GMS fallback / 레거시 경로

## 케이스 목록

### B. mutable_content 동작
| 케이스 | 설명 | 기대 |
|---|---|---|
| `b1_mutable_false` | mutable=false (기본) | GMS 직접 표시, 콜백 미호출 |
| `b2_mutable_true` | mutable=true | 콜백 호출, 앱 렌더 알림 표시(채널로 확인) |
| `b3_suppress` | suppress 테스트 | ⚠️ 앱 측 수정 필요(아래 참조) |
| `b4_timeout` | 20초 초과 | ⚠️ 앱 측 수정 필요(아래 참조) |
| `b5_use_as_v1_data_true` | use_as_v1_data_message=true | v2 기기에서의 동작 관찰 |

**b3/b4 앱 측 수정 요건:**
- b3: `onNotificationReceived`에서 `message.data["test_case"]=="b3"`면 `NotificationResponse.suppress()` 반환
- b4: 같은 조건으로 `Thread.sleep(25000)` 후 반환 → fallback 알림 표시되는지 확인

### C. AndroidNotificationV2 필드
| 케이스 | 필드 | 절차/기대 |
|---|---|---|
| `c1_tag_id_replace_1st` → `c1_tag_id_replace_2nd` | tag+id (v2 신규) | 1st 전송 후 2nd 전송 → 같은 (tag,id)이므로 **교체** (2개 안 쌓임) |
| `c2a_channel_exists` | channel_id | 생성된 채널로 표시 |
| `c2b_channel_missing` | channel_id | 없는 채널 → fallback 동작 확인 |
| `c3_icon_color_sound` | icon/color/sound | 아이콘 tint, 사운드 |
| `c4_vibrate` | vibrate_timings | 진동 패턴 (default_sound/light 병행) |
| `c5a_visibility_public` / `c5b_visibility_secret` | visibility | 잠금화면 노출/미노출 |
| `c6_notification_count` | notification_count | 배지 카운트=5 |
| `c7_image` | image (HTTPS, 1MB 제한) | 빅픽처 표시 |
| `c8_light_settings` | light_settings | LED 색상/주기 |
| `c9_click_action` | click_action | ⚠️ 매칭 intent-filter 필요(앱 측 준비) |
| `c10_loc_keys` | title_loc_key 등 | 로컬라이징 (app_name 리소스 사용) |
| `c11_misc_acceptance` | sticky/ticker/event_time/local_only/notification_priority | 수용성 확인 (notification_priority는 API25 이하 전용) |

### D. 공통 파라미터
| 케이스 | 필드 | 절차/기대 |
|---|---|---|
| `d1_ttl_zero` | ttl=0s | 오프라인 상태에서 전송 → 복귀 후 미수신(폐기) |
| `d2_collapse_key` | collapse_key | **오프라인 상태에서 3회 연속 전송** → 온라인 복귀 시 마지막 1개만 수신 |
| `d3_data_payload` | data | v2 콜백에서 `message.data` 수신 확인 |
| `d4a_restricted_package_match` | restricted_package_name | 일치 → 수신 |
| `d4b_restricted_package_mismatch` | restricted_package_name | 불일치 → 미수신 |
| `d5_analytics_label` | fcm_options.analytics_label | 콘솔 리포트 라벨 반영 |
| `d6_direct_boot_ok` | direct_boot_ok 등 3종 | 수용성만 확인 (기기 검증 어려움) |

### A. 스키마 수용성 (보류 중이나 템플릿만 준비)
| 케이스 | 설명 |
|---|---|
| `a4_both_android_configs_rejected` | android + android_v2 동시 → 400 기대 |

### E. 상태/환경 (별도 JSON 없이 절차)
- **E1 포그라운드**: 앱 켜둔 상태에서 `b2_mutable_true` 전송 → v1과 달리 표시됨 확인
- **E2 백그라운드/강제종료**: 앱 닫고 전송
- **E3 Doze**: 화면 끄고 충전 해제 → 30분 후 `b2` 전송 → 즉시 도착 여부 (remote_notification의 핵심 가치)

### F. 하위호환 (v1 flavor 앱 대상 전송)
`fcm-v1v2-flavors` 브랜치의 `v1Debug` 설치 후:
- `b2_mutable_true` → v1 notification 메시지로 번역 표시 기대
- `b5_use_as_v1_data_true` → 데이터 메시지(onMessageReceived) 기대
- `d3_data_payload` → 데이터 메시지 기대

## 참고
- `ttl`: 프로토 Duration 문자열("3600s"), 최대 4주, 미설정 시 4주
- `data` 키 예약어: "from", "message_type", "google."/"gcm.notification." 접두어 금지
- `image`: HTTPS URL, 안드로이드 1MB 제한
- `notification_priority`: Android 7.1(API 25) 이하에서만 효과 (우리 기기는 관찰 불가)
