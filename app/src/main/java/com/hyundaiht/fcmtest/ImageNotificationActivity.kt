package com.hyundaiht.fcmtest

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import android.util.Log
import com.hyundaiht.fcmtest.manager.ImageNotificationManager
import com.hyundaiht.fcmtest.manager.PushNotificationManager
import com.hyundaiht.fcmtest.ui.TextWithButton
import com.hyundaiht.fcmtest.ui.theme.NotificationTestTheme

class ImageNotificationActivity : ComponentActivity() {
    private val pushManager by lazy { PushNotificationManager(this@ImageNotificationActivity) }
    private val imageManager by lazy { ImageNotificationManager(this@ImageNotificationActivity) }

    /** 갤러리에서 이미지를 골라 그 content:// URI 로 알림을 띄우는 피커 */
    private val pickImageLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
            if (uri == null) {
                Log.d(javaClass.simpleName, "image pick canceled")
                return@registerForActivityResult
            }
            imageManager.sendBigPictureFromUri(
                title = "BigPicture URI",
                content = "선택한 사진 ($uri)",
                imageUri = uri
            )
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pushManager.createNotificationChannel()
        enableEdgeToEdge()
        setContent {
            NotificationTestTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        TextWithButton(
                            "1-1. BigPicture (Assets 이미지 + LargeIcon O) - 실행"
                        ) {
                            imageManager.sendBigPictureFromAssets(
                                title = "BigPicture Assets",
                                content = "Assets 의 image.jpg 로 표시됩니다",
                                withLargeIcon = true
                            )
                        }

                        TextWithButton(
                            "1-2. BigPicture (Assets 이미지 + LargeIcon X) - 실행"
                        ) {
                            imageManager.sendBigPictureFromAssets(
                                title = "BigPicture Assets",
                                content = "펼치면 우측 썸네일이 사라집니다",
                                withLargeIcon = false
                            )
                        }

                        TextWithButton(
                            "1-3. BigPicture (Resource 이미지) - 실행"
                        ) {
                            imageManager.sendBigPictureFromResource(
                                title = "BigPicture Resource",
                                content = "Drawable 리소스로 표시됩니다"
                            )
                        }

                        TextWithButton(
                            "1-4. BigPicture (네트워크 URL 이미지) - 실행"
                        ) {
                            imageManager.sendBigPictureFromUrl(
                                title = "BigPicture URL",
                                content = "다운로드 후 표시됩니다"
                            )
                        }

                        TextWithButton(
                            "1-5. BigPicture (갤러리 사진 = content:// URI) - 실행"
                        ) {
                            pickImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }

                        TextWithButton(
                            "2. LargeIcon 썸네일만 - 실행"
                        ) {
                            imageManager.sendLargeIconOnly(
                                title = "LargeIcon",
                                content = "우측 원형 썸네일로 표시됩니다"
                            )
                        }

                        TextWithButton(
                            "3. Messaging + Person 프로필 아이콘 - 실행"
                        ) {
                            imageManager.sendMessagingWithPersonIcon(
                                title = "Messaging 프로필 아이콘"
                            )
                        }

                        TextWithButton(
                            "4. Media + 앨범아트 - 실행"
                        ) {
                            imageManager.sendMediaWithAlbumArt(
                                title = "Wonderful music",
                                content = "My Awesome Band"
                            )
                        }

                        TextWithButton(
                            "5. 커스텀 뷰 (RemoteViews + ImageView) - 실행"
                        ) {
                            imageManager.sendCustomViewNotification(
                                title = "Custom View",
                                content = "XML 레이아웃으로 이미지를 직접 배치합니다"
                            )
                        }

                        TextWithButton(
                            "6. 전체 형태 한 번에 실행 - 실행"
                        ) {
                            imageManager.sendBigPictureFromAssets("BigPicture Assets", "LargeIcon O", true)
                            imageManager.sendBigPictureFromResource("BigPicture Resource", "Drawable 이미지")
                            imageManager.sendBigPictureFromUrl("BigPicture URL", "네트워크 이미지")
                            imageManager.sendLargeIconOnly("LargeIcon", "썸네일만")
                            imageManager.sendMessagingWithPersonIcon("Messaging 아이콘")
                            imageManager.sendMediaWithAlbumArt("Wonderful music", "My Awesome Band")
                            imageManager.sendCustomViewNotification("Custom View", "RemoteViews 이미지")
                        }
                    }
                }
            }
        }
    }

    companion object {
        fun createIntent(context: android.content.Context): Intent =
            Intent(context, ImageNotificationActivity::class.java)
    }
}