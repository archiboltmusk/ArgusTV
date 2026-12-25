package app.argus.tv

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import app.argus.tv.data.WatchHistoryStore
import app.argus.tv.ui.HomeScreen

class MainActivity : ComponentActivity() {
    private val homeResetSignal = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val historyStore = WatchHistoryStore(applicationContext)
        setContent {
            HomeScreen(
                historyStore = historyStore,
                homeResetToken = homeResetSignal.intValue
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) {
            homeResetSignal.intValue += 1
        }
    }
}
