package com.hyundaiht.fcmtest

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * FCM AndroidConfigV2 click_action 테스트용 Activity
 *
 * 알림의 click_action 필드와 아래 intent-filter의 action이 매칭되면
 * 이 Activity가 실행된다. (manifest에 등록됨)
 */
class ClickTestActivity : ComponentActivity() {
    private val tag = javaClass.simpleName
    private var extrasText by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // FCM이 알림 페이로드의 data를 intent extras로 전달한다
        val extras = intent?.extras
        if (extras != null) {
            val sb = StringBuilder()
            for (key in extras.keySet()) {
                val value = extras.get(key)
                if (key.startsWith("google.") || key.startsWith("gcm.")) continue
                sb.appendLine("$key = $value")
            }
            extrasText = sb.toString()
        }
        Log.d(tag, "onCreate extras = $extrasText")

        setContent {
            MaterialTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "click_action 테스트 성공",
                            fontSize = 22.sp
                        )
                        Text(
                            modifier = Modifier.padding(top = 8.dp),
                            text = "알림 클릭으로 이 화면이 실행되었습니다.",
                            fontSize = 14.sp
                        )
                        if (extrasText.isNotBlank()) {
                            Text(
                                modifier = Modifier.padding(top = 16.dp),
                                text = "전달된 data extras:",
                                fontSize = 14.sp
                            )
                            Text(
                                text = extrasText,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}