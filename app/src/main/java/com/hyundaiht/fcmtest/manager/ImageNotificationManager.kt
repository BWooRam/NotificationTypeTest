package com.hyundaiht.fcmtest.manager

import android.Manifest
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.net.Uri
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import com.hyundaiht.fcmtest.R
import java.io.InputStream
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

/**
 * 이미지가 들어가는 알림의 모든 형태를 테스트하기 위한 매니저
 *
 * 1. BigPictureStyle  : Assets / Resource / 네트워크 URL
 * 2. LargeIcon        : 접힌 상태 오른쪽 썸네일
 * 3. MessagingStyle    : Person 프로필 아이콘
 * 4. MediaStyle        : 앨범아트 + 미디어 컨트롤
 * 5. RemoteViews      : 커스텀 레이아웃 + ImageView
 */
class ImageNotificationManager(
    private val context: Context
) {
    companion object {
        private const val TAG = "ImageNotificationManager"

        /** BigPicture 는 약 2:1 비율로 크롭되므로 2:1 이미지가 무난하다 */
        const val SAMPLE_IMAGE_URL = "https://picsum.photos/800/400"
        private const val MAX_IMAGE_DIMENSION = 1024
    }

    // ==================== 공통 ====================

    private fun hasPermission(): Boolean {
        val granted = ActivityCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) Log.e(TAG, "POST_NOTIFICATIONS not permission")
        return granted
    }

    private fun notify(notification: Notification, id: Int = UUID.randomUUID().hashCode()) {
        if (!hasPermission()) return
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    // ==================== 이미지 로딩 (소스별) ====================

    private fun bitmapFromAssets(fileName: String): Bitmap? = runCatching {
        context.assets.open(fileName).use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    private fun bitmapFromResource(resId: Int): Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, resId)
    }.getOrNull()

    /**
     * URL -> InputStream -> Bitmap
     * 메모리 보호를 위해 [maxDimension] 이하로 inSampleSize 다운스케일
     */
    private fun bitmapFromUrl(
        imageUrl: String,
        maxDimension: Int = MAX_IMAGE_DIMENSION
    ): Bitmap? {
        return try {
            // 1차: 이미지 크기만 확인 (inJustDecodeBounds)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            URL(imageUrl).openStream().use { BitmapFactory.decodeStream(it, null, bounds) }

            // 2차: inSampleSize 계산 후 실제 디코딩
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDimension ||
                bounds.outHeight / sampleSize > maxDimension
            ) {
                sampleSize *= 2
            }

            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            URL(imageUrl).openStream().use { BitmapFactory.decodeStream(it, null, options) }
        } catch (e: Exception) {
            Log.e(TAG, "bitmapFromUrl failed", e)
            null
        }
    }

    /**
     * content:// URI -> Bitmap
     * minSdk 28 이라 ImageDecoder 사용 가능 (BitmapFactory 의 현대적 대체재)
     * - setTargetSampleSize 로 다운스케일하여 메모리 보호
     */
    private fun bitmapFromUri(uri: Uri, maxDimension: Int = MAX_IMAGE_DIMENSION): Bitmap? {
        return try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                // RemoteViews(알림) 에는 소프트웨어 비트맵만 전달 가능
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > maxDimension) {
                    decoder.setTargetSampleSize((longest + maxDimension - 1) / maxDimension)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "bitmapFromUri failed", e)
            null
        }
    }

    // ==================== 1. BigPictureStyle ====================

    /** 1-1. Assets 이미지로 BigPicture. [withLargeIcon] = 펼침 시 우측 썸네일 유지 여부 */
    fun sendBigPictureFromAssets(title: String, content: String, withLargeIcon: Boolean) {
        val bitmap = bitmapFromAssets("image.jpg")
        if (bitmap == null) {
            Log.e(TAG, "assets image.jpg load failed")
            return
        }

        val style = NotificationCompat.BigPictureStyle()
            .bigPicture(bitmap)
            .bigLargeIcon(if (withLargeIcon) bitmap else null)

        val notification = NotificationCompat.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(style)
            .build()

        notify(notification)
    }

    /** 1-2. 리소스 Drawable 이미지로 BigPicture */
    fun sendBigPictureFromResource(title: String, content: String) {
        val bitmap = bitmapFromResource(R.drawable.ic_launcher_background)
        if (bitmap == null) {
            Log.e(TAG, "resource image load failed")
            return
        }

        val notification = NotificationCompat.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigPictureStyle().bigPicture(bitmap))
            .build()

        notify(notification)
    }

    /** 1-3. 네트워크 URL 이미지를 받아서 BigPicture (백그라운드 다운로드) */
    fun sendBigPictureFromUrl(title: String, content: String, imageUrl: String = SAMPLE_IMAGE_URL) {
        thread(name = "image-noti-download") {
            val bitmap = bitmapFromUrl(imageUrl)
            if (bitmap == null) {
                Log.e(TAG, "download failed : $imageUrl")
                return@thread
            }

            val notification = NotificationCompat.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(content)
                .setStyle(NotificationCompat.BigPictureStyle().bigPicture(bitmap))
                .build()

            notify(notification)
        }
    }

    /** 1-5. 갤러리 등에서 받은 content:// URI 이미지로 BigPicture (URI + ImageDecoder) */
    fun sendBigPictureFromUri(title: String, content: String, imageUri: Uri) {
        val bitmap = bitmapFromUri(imageUri)
        if (bitmap == null) {
            Log.e(TAG, "uri decode failed : $imageUri")
            return
        }

        val notification = NotificationCompat.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigPictureStyle().bigPicture(bitmap))
            .build()

        notify(notification)
    }

    // ==================== 2. LargeIcon (썸네일) ====================

    /** 접힌 상태에서 제목/본문 오른쪽에 표시되는 원형 썸네일. 스타일과 조합 가능 */
    fun sendLargeIconOnly(title: String, content: String) {
        val bitmap = bitmapFromAssets("image.jpg")

        val builder = NotificationCompat.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)

        if (bitmap != null) {
            builder.setLargeIcon(bitmap)
        } else {
            // Bitmap 이 없어도 Icon 객체로 지정 가능
            builder.setLargeIcon(Icon.createWithResource(context, R.drawable.ic_launcher_background))
        }

        notify(builder.build())
    }

    // ==================== 3. MessagingStyle + Person 아이콘 ====================

    /** 채팅 알림에서 발신자 프로필 아바타로 이미지가 들어가는 형태 */
    fun sendMessagingWithPersonIcon(title: String) {
        val senderIcon = IconCompat.createWithResource(context, R.drawable.ic_launcher_foreground)

        val sender = Person.Builder()
            .setName("Person")
            .setIcon(senderIcon)
            .build()
        val me = Person.Builder().setName("Me").build()

        val style = NotificationCompat.MessagingStyle(me)
            .setConversationTitle(title)
            .addMessage(
                NotificationCompat.MessagingStyle.Message(
                    "사진 보내드립니다",
                    System.currentTimeMillis(),
                    sender
                )
            )
            .addMessage(
                NotificationCompat.MessagingStyle.Message(
                    "받았습니다",
                    System.currentTimeMillis(),
                    me
                )
            )

        val notification = NotificationCompat.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setStyle(style)
            .build()

        notify(notification)
    }

    // ==================== 4. MediaStyle + 앨범아트 ====================

    /**
     * 미디어 재생 알림: LargeIcon 에 앨범아트 + MediaStyle + 컨트롤 액션
     * MediaStyle 은 androidx.media 없이 platform Notification.Builder 사용
     */
    fun sendMediaWithAlbumArt(title: String, content: String) {
        val albumArt = bitmapFromAssets("image.jpg")

        val builder = Notification.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.baseline_arrow_back_ios_24),
                    "Previous",
                    null
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.baseline_arrow_forward_ios_24),
                    "Pause",
                    null
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.outline_power_settings_new_24),
                    "Next",
                    null
                ).build()
            )
            .setStyle(Notification.MediaStyle())

        if (albumArt != null) builder.setLargeIcon(albumArt)

        notify(builder.build())
    }

    // ==================== 5. RemoteViews 커스텀 레이아웃 ====================

    /**
     * 접힘 / 펼침 각각 XML 레이아웃을 직접 구성하는 형태.
     * - 접힘: 약 50dp 이내 (작은 아이콘 + 텍스트)
     * - 펼침: 최대 약 256dp (이미지 포함 자유 배치)
     */
    fun sendCustomViewNotification(title: String, content: String) {
        val bitmap = bitmapFromAssets("image.jpg")

        val collapsedView = RemoteViews(context.packageName, R.layout.notification_image_collapsed).apply {
            setTextViewText(R.id.title_text, title)
            setTextViewText(R.id.content_text, content)
            setImageViewResource(R.id.small_icon, R.drawable.ic_launcher_foreground)
        }

        val expandedView = RemoteViews(context.packageName, R.layout.notification_image_expanded).apply {
            setTextViewText(R.id.title_text, title)
            setTextViewText(R.id.content_text, content)
            if (bitmap != null) {
                setImageViewBitmap(R.id.image_view, bitmap)
            } else {
                setImageViewResource(R.id.image_view, R.drawable.ic_launcher_background)
            }
        }

        val notification = Notification.Builder(context, PushNotificationManager.NOTI_CHANNEL_ID_DEFAULT)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setCustomContentView(collapsedView)
            .setCustomBigContentView(expandedView)
            .build()

        notify(notification)
    }
}