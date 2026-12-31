package studio.bloodshot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import studio.bloodshot.ui.StudioScaffold
import studio.bloodshot.ui.StudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContent { StudioTheme { StudioScaffold((application as StudioApp)::studio) } }
    }
}
