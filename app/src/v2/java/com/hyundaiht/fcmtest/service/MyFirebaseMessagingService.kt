package com.hyundaiht.fcmtest.service

import android.app.PendingIntent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.NotificationResponse
import com.google.firebase.messaging.RemoteMessage
import com.hyundaiht.fcmtest.R
import com.hyundaiht.fcmtest.manager.PushNotificationManager

/**
 * FCM AndroidConfigV2 (EAP) 클라이언트
 *
 * v1 과 달리 서버가 android_v2.remote_notification 을 보내면
 * GMS Core 가 알림 posting 을 주관하고, 앱은 [onNotificationReceived] 에서
 * 알림을 수정/억제하여 [NotificationResponse] 로 반환한다.
 *
 * - RemoteNotification (mutable_content=true) -> onNotificationReceived
 * - BackgroundSync                          -> onBackgroundSyncReceived
 * - v2 콜백 미구현 앱에는 자동으로 v1 onMessageReceived 로 폴백 (하위호환)
 *
 * 주의:
 * - 20초 안에 NotificationResponse 를 반환해야 함 (초과 시 GMS Core 가 fallback 알림 표시)
 * - 백그라운드 suppress 는 트래픽의 25% 까지만 허용 (초과 시 fallback 강제 표시)
 */
class MyFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        // 프로세스 내에서 1회 조회 후 캐시 (서비스 인스턴스가 재생성돼도 유지)
        var cachedFid: String? = null
    }

    private fun pid(): Int = android.os.Process.myPid()

    override fun onCreate() {
        super.onCreate()
        // [PID 비교 포인트] 콜드스타트 시 여기 로그의 PID가 새로 찍힘 (Start proc과 동일)
        Log.d(javaClass.simpleName, "[PID ${pid()}] 서비스 onCreate - FCM 프로세스 시작/재사용 지점")
        // FID 조회 (이중 게시 검증용: 앱 렌더/백업 시점의 등록 식별)
        com.google.firebase.installations.FirebaseInstallations.getInstance()
            .id
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    cachedFid = task.result
                    Log.d(javaClass.simpleName, "[PID ${pid()}] FID 조회 완료 fid=${task.result}")
                } else {
                    Log.w(javaClass.simpleName, "FID 조회 실패: ${task.exception}")
                }
            }
    }

    override fun onNewToken(token: String) {
        Log.d(javaClass.simpleName, "[PID ${pid()}] onNewToken fid=$cachedFid token=$token")
    }

    /**
     * v1 폴백 경로 확인용.
     * android_v2 가 use_as_v1_data_message 등으로 v1 데이터 메시지로 전달되면 여기로 온다.
     * v2 테스트 중 이 로그가 찍히면 페이로드/플래그 문제.
     */
    override fun onMessageReceived(message: RemoteMessage) {
        Log.w(
            javaClass.simpleName,
            "[PID ${pid()}] onMessageReceived v1 fallback 호출됨 data=${message.data} notification=${message.notification}"
        )
    }

    /**
     * RemoteNotification (mutable_content: true) 수신.
     * 20초 이내에 NotificationResponse 반환 필수.
     */
    override fun onNotificationReceived(message: RemoteMessage): NotificationResponse {
        val testCase = message.data["test_case"]
        Log.d(
            javaClass.simpleName,
            "onNotificationReceivedV2 [PID ${pid()}] fid=$cachedFid msgId=${message.messageId} testCase=$testCase data=${message.data}"
        )

        // 백업 Notification 테스트 분기 (Confluence 문서 4) 섹션)
        when (testCase) {
            // 조건 2: 20초 초과 -> GMS가 백업 알림 게시해야 함
            // delay_seconds 로 지연 시간 제어 (Postman 페이로드에서 조절, 기본 25초)
            "timeout" -> {
                val delaySec = message.data["delay_seconds"]?.toLongOrNull() ?: 25L
                Log.d(javaClass.simpleName, "[PID ${pid()}] timeout test: ${delaySec}초 지연 시작")
                Thread.sleep(delaySec * 1000)
                Log.d(javaClass.simpleName, "[PID ${pid()}] timeout test: ${delaySec}초 지연 끝, 응답 반환")
            }
            // 조건 3: 처리 중 크래시 -> 백업 경로
            "crash" -> throw IllegalStateException("백업 알림 테스트용 의도적 크래시")
            // 조건 4: 억제 -> 백그라운드 25% 한도 초과 시 백업 게시
            "suppress" -> {
                Log.d(javaClass.simpleName, "[PID ${pid()}] 응답 반환: suppress() - 알림 미표시 요청")
                return NotificationResponse.suppress()
            }
        }

        // 서버의 fallback notification 페이로드 (있으면 유지하는 게 기본 전략)
        val serverNotif = message.notification
        val title = "[앱렌더] " + (serverNotif?.title ?: "제목 없음")
        val body = serverNotif?.body ?: "내용 없음"

        // 채널 보장 (v2 도 채널 생성 책임은 앱에 있음)
        val pushManager = PushNotificationManager(this)
        pushManager.createNotificationChannel()

        // 알림 탭 -> 앱 실행 (contentIntent 없으면 탭해도 아무 동작 없음)
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(
            this,
            PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT
        )
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        // 반환된 Notification 이 서버의 fallback 알림을 대체하여 표시됨
        val tag = "v2_remote_notification"
        val id = message.data["id"]?.toIntOrNull() ?: 200
        Log.d(javaClass.simpleName, "[PID ${pid()}] 응답 반환: create(tag=$tag, id=$id, [앱렌더]) fid=$cachedFid")
        return NotificationResponse.create(tag, id, notification)
    }

    /**
     * BackgroundSync 수신. 사용자 알림 표시 용도로 쓰면 안 됨 (지연/배치될 수 있음).
     * 여기서는 데이터 동기화 트리거만 수행.
     */
    override fun onBackgroundSyncReceived(message: RemoteMessage) {
        Log.d(javaClass.simpleName, "[PID ${pid()}] onBackgroundSyncReceived fid=$cachedFid msgId=${message.messageId} data = ${message.data}")
        val syncAction = message.data["sync_action"]
        // TODO: 서버 상태 동기화 / 캐시 갱신 등 수행
        Log.d(javaClass.simpleName, "syncAction = $syncAction")
        // 실행 종료 -> GMS Core 가 메시지 처리 완료로 간주하고 unbind
    }

    /**
     * FCM 이 대기 중 메시지를 삭제한 경우 (장기 미접속, 서버 큐 초과 등).
     * 전체 동기화 재수행 권장.
     */
    override fun onDeletedMessages() {
        Log.d(javaClass.simpleName, "[PID ${pid()}] onDeletedMessages - 전체 동기화 권장")
    }
}