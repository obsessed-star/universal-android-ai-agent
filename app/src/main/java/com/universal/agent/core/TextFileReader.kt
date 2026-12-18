package com.universal.agent.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** Opens only a caller-provided, user-selected stream and never executes its contents. */
internal object TextFileReader {
    const val MaxBytes=32*1024
    sealed interface Result {
        data class Text(val value:String):Result
        data object TooLarge:Result
        data object Unsupported:Result
        data object Unreadable:Result
        data object Empty:Result
    }

    private val tr=Locale.forLanguageTag("tr")
    private val syntax=Regex("""(?:metin dosyasini buyuk yaziyla ac|metin dosyasini ac|txt dosyasini (?:ac|goster)|dosyadan buyuk yaziyla oku|dosyayi buyuk yaziyla goster)""")
    private val english=Regex("""(?:open|show|read) (?:this |the |a )?(?:text|\.?txt) file (?:in|with) (?:large print|large text|big text)""")
    private fun englishFold(s:String)=s.trim().lowercase(Locale.ROOT).replace(Regex("[ \t]+")," ")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    fun isRequest(input:String):Boolean{
        val s=fold(input.take(135))
        val en=englishFold(input.take(135))
        val m=syntax.find(s) ?: english.find(en)?.let {
            return it.range.first==0 && (it.range.last==en.lastIndex || en[it.range.last+1] in ": ?!.\n")
        } ?: return false
        return m.range.first==0 && (m.range.last==s.lastIndex || s[m.range.last+1] in ": ?!.\n")
    }
    fun accepts(input:String):Boolean=input.length<=125 && input.none(Char::isISOControl) &&
        (syntax.matches(fold(input).trimEnd('!','?','.').trimEnd()) || english.matches(englishFold(input).trimEnd('!','?','.').trimEnd()))

    fun read(open:()->InputStream?):Result{
        val bytes=try{
            val stream=open() ?: return Result.Unreadable
            stream.use{ source ->
                val data=ByteArrayOutputStream()
                val buffer=ByteArray(2048)
                while(data.size()<=MaxBytes){
                    val n=source.read(buffer,0,minOf(buffer.size,MaxBytes+1-data.size()))
                    if(n<0)break
                    if(n==0){
                        val single=source.read()
                        if(single<0)break
                        data.write(single)
                    }else data.write(buffer,0,n)
                }
                if(data.size()>MaxBytes)return Result.TooLarge
                data.toByteArray()
            }
        }catch(_:IOException){return Result.Unreadable}catch(_:SecurityException){return Result.Unreadable}
          catch(_:IllegalArgumentException){return Result.Unreadable}
        fun bom(vararg prefix:Int)=bytes.size>=prefix.size && prefix.indices.all{
            (bytes[it].toInt() and 255)==prefix[it]
        }
        if(bom(0,0,254,255) || bom(255,254,0,0))return Result.Unsupported
        val (charset,offset)=when{
            bom(239,187,191)->Charsets.UTF_8 to 3
            bom(255,254)->Charsets.UTF_16LE to 2
            bom(254,255)->Charsets.UTF_16BE to 2
            else->Charsets.UTF_8 to 0
        }
        val text=try{
            charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes,offset,bytes.size-offset)).toString()
        }catch(_:CharacterCodingException){return Result.Unsupported}
        if(text.any{it.isISOControl() && it !in "\r\n\t"})return Result.Unsupported
        return if(text.isBlank()) Result.Empty else Result.Text(text)
    }
}
