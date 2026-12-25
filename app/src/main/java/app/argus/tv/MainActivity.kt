package app.argus.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.argus.tv.data.WatchHistoryStore
import app.argus.tv.ui.HomeScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val historyStore = WatchHistoryStore(applicationContext)
        setContent {
            HomeScreen(historyStore = historyStore)
        }
    }
}
