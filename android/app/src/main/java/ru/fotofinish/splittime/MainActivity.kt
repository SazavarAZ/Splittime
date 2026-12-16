package ru.fotofinish.splittime

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ru.fotofinish.splittime.ui.SplitTimeApp

class MainActivity : ComponentActivity() {
    /** «+» / «−» на «Тренировке». true — клавиша обработана и громкость не меняется. */
    var onVolumeKey: ((Boolean) -> Boolean)? = null

    /** fotofinish://coach. Пока экран не подписался, ссылка ждёт. */
    var onCoachLink: ((String) -> Unit)? = null
        set(value) {
            field = value
            val pending = pendingCoach
            if (value != null && pending != null) {
                pendingCoach = null
                value(pending)
            }
        }

    private var pendingCoach: String? = null

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val up = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> true
            KeyEvent.KEYCODE_VOLUME_DOWN -> false
            else -> return super.onKeyDown(keyCode, event)
        }
        if (event.repeatCount > 0) return true
        return if (onVolumeKey?.invoke(up) == true) true else super.onKeyDown(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        offerCoach(intent?.dataString)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        // Модель — раньше темы: она читает выбранное оформление, и первый же кадр уже в нём.
        val model = androidx.lifecycle.ViewModelProvider(this)[ru.fotofinish.splittime.ui.ConsoleViewModel::class.java]
        setContent { ru.fotofinish.splittime.ui.SplitTimeTheme { SplitTimeApp(model) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        offerCoach(intent.dataString)
    }

    private fun offerCoach(raw: String?) {
        if (raw.isNullOrBlank() || !raw.startsWith("fotofinish://")) return
        val handler = onCoachLink
        if (handler == null) pendingCoach = raw else handler(raw)
    }
}
