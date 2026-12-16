package com.universal.agent.core

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** One approved foreground utterance. Never selects a network voice. */
internal class LocalSpeechPlayer(private val context:Context) {
    enum class State(val label:String) {
        LOADING("Preparing offline voice…"), PLAYING("Reading aloud…"),
        DONE("Finished reading"), NO_VOICE("No suitable offline voice is installed on this device."),
        ERROR("Android couldn't finish reading aloud.")
    }
    private val main=Handler(Looper.getMainLooper())
    private var token=0L
    private var engine:TextToSpeech?=null
    private var timer:Runnable?=null
    fun stop() {
        token++
        timer?.let(main::removeCallbacks)
        timer=null
        val old=engine
        engine=null
        try{old?.stop()}catch(_:RuntimeException){}
        try{old?.shutdown()}catch(_:RuntimeException){}
    }
    fun speak(text:String, report:(State)->Unit) {
        stop()
        val id=token
        val key="orbit-local-"+id
        fun finish(state:State){ if(id==token){stop();report(state)} }
        fun deadline(ms:Long){
            timer?.let(main::removeCallbacks)
            timer=Runnable{finish(State.ERROR)}.also{main.postDelayed(it,ms)}
        }
        report(State.LOADING)
        deadline(9000)
        try{
            engine=TextToSpeech(context.applicationContext){ status ->
                main.post start@{
                    if(id!=token)return@start
                    val t=engine ?: return@start
                    try{
                        if(status!=TextToSpeech.SUCCESS){finish(State.ERROR);return@start}
                        val language = if (text.any { it in "çÇğĞıİöÖşŞüÜ" }) "tr" else "en"
                        val voice=t.voices.orEmpty().filter{v->v.locale.language==language &&
                            !v.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features.orEmpty()}
                            .maxByOrNull{it.quality}
                        if(voice==null || t.setVoice(voice)!=TextToSpeech.SUCCESS ||
                            t.voice?.let{it.name!=voice.name || it.isNetworkConnectionRequired}!=false){
                            finish(State.NO_VOICE);return@start
                        }
                        val listener=object:UtteranceProgressListener(){
                            override fun onStart(s:String){if(s==key)main.post{if(id==token)report(State.PLAYING)}}
                            override fun onDone(s:String){if(s==key)main.post{finish(State.DONE)}}
                            @Deprecated("Android requires the legacy callback")
                            override fun onError(s:String){if(s==key)main.post{finish(State.ERROR)}}
                            override fun onError(s:String,code:Int){if(s==key) main.post{
                                finish(if(code==TextToSpeech.ERROR_NOT_INSTALLED_YET)State.NO_VOICE else State.ERROR)
                            }}
                        }
                        if(t.setOnUtteranceProgressListener(listener)!=TextToSpeech.SUCCESS){
                            finish(State.ERROR);return@start
                        }
                        deadline(120000)
                        if(t.speak(text,TextToSpeech.QUEUE_FLUSH,Bundle(),key)!=TextToSpeech.SUCCESS)finish(State.ERROR)
                    }catch(_:RuntimeException){finish(State.ERROR)}
                }
            }
        }catch(_:RuntimeException){finish(State.ERROR)}
    }
}
