// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.net.URL
import javax.net.ssl.HttpsURLConnection

object Artwork {
    private val cache=object:android.util.LruCache<String,Bitmap>(8*1024*1024){
        override fun sizeOf(key:String,value:Bitmap):Int=value.allocationByteCount
    }
    fun remote(address:String):Bitmap? {
        if(!Catalog.https(address))return null
        cache.get(address)?.let{return it}
        return runCatching{
            val c=URL(address).openConnection() as HttpsURLConnection
            c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=5000
            try{
                if(c.responseCode!=200 || c.contentType?.startsWith("image/")!=true)return null
                val out=java.io.ByteArrayOutputStream()
                c.inputStream.use{input->
                    val buffer=ByteArray(8192)
                    while(true){val n=input.read(buffer);if(n<0)break;if(out.size()+n>3*1024*1024)return null;out.write(buffer,0,n)}
                }
                val bytes=out.toByteArray()
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth>16000||bounds.outHeight>16000)return null
                var sample=1
                while(maxOf(bounds.outWidth,bounds.outHeight)/sample>512)sample*=2
                val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
                if(bitmap!=null)cache.put(address,bitmap)
                bitmap
            }finally{c.disconnect()}
        }.getOrNull()
    }
}
