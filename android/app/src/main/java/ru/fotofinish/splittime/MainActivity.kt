package ru.fotofinish.splittime

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ru.fotofinish.splittime.link.Mp4Stamp
import ru.fotofinish.splittime.ui.SplitTimeApp

class MainActivity : ComponentActivity() {
    /** «+» / «−» на «Тренировке». true — клавиша обработана и громкость не меняется. */
    var onVolumeKey: ((Boolean) -> Boolean)? = null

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
        Mp4Stamp.load(assets)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent { SplitTimeApp() }
    }
}
