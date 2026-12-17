package com.cardtable.kw.app

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.cardtable.kw.FLEMISH_BOT_NAMES
import com.cardtable.kw.KwPlatform
import com.cardtable.kw.KwRoot
import com.cardtable.kw.jvm.JniKwEngine
import com.cardtable.platform.AppConfig
import com.cardtable.platform.jvm.FileStorage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppConfig.botNames = FLEMISH_BOT_NAMES
        val log = { m: String -> Log.i("kw", m); Unit }
        val models = ModelFiles.installAll(applicationContext)
        val platform = KwPlatform(
            engine = JniKwEngine(models.path, log),
            storage = FileStorage(applicationContext.filesDir),
            log = log,
            epochMillis = System::currentTimeMillis,
            systemLanguage = java.util.Locale.getDefault().language,
        )
        setContent { KwRoot(platform) }
    }
}
