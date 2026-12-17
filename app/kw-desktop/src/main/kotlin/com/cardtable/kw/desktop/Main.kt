package com.cardtable.kw.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.cardtable.kw.FLEMISH_BOT_NAMES
import com.cardtable.kw.KwPlatform
import com.cardtable.kw.KwRoot
import com.cardtable.kw.jvm.JniKwEngine
import com.cardtable.kw.jvm.KwNative
import com.cardtable.platform.AppConfig
import com.cardtable.platform.desktop.appResources
import com.cardtable.platform.desktop.dataDir
import com.cardtable.platform.jvm.FileStorage
import java.io.File

/** Desktop shell: loads kw_mobile JNI library + optional models, runs KwRoot in a phone-shaped window. */
fun main() {
    val resources = appResources()
    val library = File(resources, "native/" + System.mapLibraryName("kw_mobile"))
    KwNative.load = { System.load(library.absolutePath) }
    AppConfig.botNames = FLEMISH_BOT_NAMES
    val log = { m: String -> System.err.println("kw: $m") }
    val platform = KwPlatform(
        engine = JniKwEngine(File(resources, "models").path, log),
        storage = FileStorage(dataDir("Kleurenwiezen")),
        log = log,
        epochMillis = System::currentTimeMillis,
        systemLanguage = java.util.Locale.getDefault().language,
    )
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Kleurenwiezen",
            state = rememberWindowState(size = DpSize(460.dp, 900.dp)),
        ) {
            KwRoot(platform)
        }
    }
}
