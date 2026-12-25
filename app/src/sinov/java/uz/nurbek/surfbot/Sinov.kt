package uz.nurbek.surfbot

import android.content.Intent
import android.util.Log

/** Emulator test only: starts a stream to a local test server. The real app has an empty version of this. */
object Sinov {
    fun intent(cfg: Settings, i: Intent?) {
        when (i?.getStringExtra("sinov")) {
            "strim" -> {
                cfg.youtubeOn = false; cfg.tiktokOn = true; cfg.tiktokUrl = "rtmp://10.0.2.2:1935/live"; cfg.tiktokKey = "sinov"
                Log.i("SurfBot", "SINOV strim: ${cfg.tiktokKey == "sinov"} ${BotService.instance?.startStreams()}")
            }
            "yozuv" -> BotService.instance?.startRecording()
            "stop" -> { Log.i("SurfBot", "SINOV jonli: ${BotService.instance?.live?.toList()}"); BotService.instance?.stopStreams(); BotService.instance?.stopRecording() }
        }
    }
}
