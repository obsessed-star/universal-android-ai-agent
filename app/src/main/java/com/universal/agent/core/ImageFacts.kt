package com.universal.agent.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.NumberFormat
import java.util.Locale

internal object ImageFacts {
    private val tr=Locale.forLanguageTag("tr")
    private val exact=Regex("""(?:(?:fotografin|gorselin|resmin) (?:boyutunu|cozunurlugunu|dosya boyutunu|bilgilerini|bicimini) (?:goster|soyle)|(?:fotograf|gorsel|resim) bilgilerini goster|fotograf kac piksel)""")
    private val opener=Regex("""^(?:(?:fotografin|gorselin|resmin) (?:boyutunu|cozunurlugunu|dosya boyutunu|bilgilerini|bicimini)|(?:fotograf|gorsel|resim) bilgileri(?:ni)?|fotograf kac piksel)(?=[:\s?!]|$)""")
    private val kinds=mapOf("image/jpeg" to "JPEG","image/png" to "PNG","image/webp" to "WebP","image/gif" to "GIF",
        "image/bmp" to "BMP","image/x-ms-bmp" to "BMP","image/heif" to "HEIF","image/heic" to "HEIC","image/avif" to "AVIF")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    private val english=Regex("""(?:what are (?:the )?dimensions of (?:this |the )?(?:image|photo|picture)|(?:show|tell) me (?:the )?(?:dimensions|resolution|file size) of (?:this |the )?(?:image|photo|picture))""")
    private fun plainEnglish(s:String)=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('!','?','.').trimEnd()
        .removePrefix("please ").removeSuffix(" please")
    fun isRequest(s:String)=opener.containsMatchIn(fold(s.take(135))) || (s.length<=125 && english.matches(plainEnglish(s)))
    fun accepts(s:String)=s.length<=125 && s.none(Char::isISOControl) &&
        (exact.matches(fold(s).trimEnd('!','?','.').trimEnd()) || english.matches(plainEnglish(s)))

    data class Facts(val width:Int,val height:Int,val format:String,val bytes:Long?){
        fun rows():List<Pair<String,String>> {
            val size=bytes?.let{
                val fmt=NumberFormat.getNumberInstance(Locale.ENGLISH).apply{maximumFractionDigits=1}
                when {
                    it<1_000 -> fmt.format(it)+" bytes"
                    it<1_000_000 -> fmt.format(it/1_000.0)+" KB"
                    else -> fmt.format(it/1_000_000.0)+" MB"
                }
            } ?: "Unknown"
            val ratio=gcd(width,height)
            return listOf("Dimensions" to "$width × $height","Aspect ratio" to (width/ratio).toString()+":"+(height/ratio),
                "File format" to format,"File size" to size)
        }
        private fun gcd(a:Int,b:Int):Int=if(b==0)a else gcd(b,a%b)
    }

    fun summarize(width:Int,height:Int,mime:String?,bytes:Long?):Facts?{
        if(width !in 1..100_000 || height !in 1..100_000)return null
        return Facts(width,height,kinds[mime?.lowercase(Locale.ROOT)] ?: "Unknown",bytes?.takeIf{it>0})
    }

    internal data class Header(val bytes:ByteArray,val reachedEnd:Boolean)
    internal fun header(input:InputStream, max:Int=1_048_576):Header {
        require(max in 1..1_048_576)
        val output=ByteArrayOutputStream(minOf(4096,max))
        val buffer=ByteArray(minOf(8192,max))
        while(output.size()<max){
            val n=input.read(buffer,0,minOf(buffer.size,max-output.size()))
            if(n<0)return Header(output.toByteArray(),true)
            if(n==0)throw IOException("Input stream did not advance")
            output.write(buffer,0,n)
        }
        return Header(output.toByteArray(),false)
    }
}
