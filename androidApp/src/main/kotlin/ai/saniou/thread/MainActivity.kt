package ai.saniou.thread

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ai.saniou.thread.v2.app.ThreadV2App

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Thread 2.0 is the only UI; the v1 shell was deleted.
        setContent { ThreadV2App(di = createAppDi()) }
    }
}
