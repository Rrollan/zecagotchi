package com.solagotchi

import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import java.io.BufferedInputStream
import java.util.concurrent.Executors

/** Decode the Android cues off the render thread. A missing mixer is harmless. */
internal class Chimes(private val enabled:Boolean):AutoCloseable{
    private val actor=Executors.newSingleThreadExecutor{r->Thread(r,"Island sound").apply{isDaemon=true}}
    private val sounds=arrayOfNulls<Clip>(5)
    @Volatile var muted=false
    init {
        if(enabled)actor.execute {
            for(i in sounds.indices){
                sounds[i]=runCatching {
                    BufferedInputStream(Stage.resources.assets.open("park_note$i.wav")).use{data->
                        AudioSystem.getAudioInputStream(data).use{stream->
                            AudioSystem.getClip().apply{open(stream)}
                        }
                    }
                }.getOrNull()
            }
        }
    }
    fun note(i:Int){
        if(!enabled || muted)return
        actor.execute{
            val clip=sounds.getOrNull(i) ?: return@execute
            if(!muted){clip.stop();clip.framePosition=0;clip.start()}
        }
    }
    override fun close(){
        actor.execute {sounds.forEach{it?.close()}}
        actor.shutdown()
    }
}
