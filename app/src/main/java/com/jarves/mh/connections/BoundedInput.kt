package com.jarves.mh.connections

import java.io.InputStream
import java.io.ByteArrayOutputStream

/** Android 28-compatible equivalent of readNBytes; never reads beyond limit. */
internal fun InputStream.readBounded(limit: Int): ByteArray {
    require(limit>=0)
    val out=ByteArrayOutputStream(minOf(limit,8192)); val buffer=ByteArray(minOf(limit,8192).coerceAtLeast(1))
    while(out.size()<limit) {val count=read(buffer,0,minOf(buffer.size,limit-out.size()));if(count<0) break;if(count==0) continue;out.write(buffer,0,count)}
    return out.toByteArray()
}
internal fun InputStream.limitBytes(max: Int): InputStream = object: java.io.FilterInputStream(this) {
    var count=0
    override fun read(): Int {val value=super.read();if(value>=0 && ++count>max) throw IntegrationFailure("Response exceeds byte limit");return value}
    override fun read(bytes: ByteArray,off: Int,len: Int): Int {val n=`in`.read(bytes,off,minOf(len,(max-count+1).coerceAtLeast(1)));if(n>0) {count+=n;if(count>max) throw IntegrationFailure("Response exceeds byte limit")};return n}
}
