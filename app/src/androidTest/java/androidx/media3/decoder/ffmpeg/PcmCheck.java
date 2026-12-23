package androidx.media3.decoder.ffmpeg;
import android.content.Context;
import androidx.media3.common.*;
import androidx.media3.decoder.*;
import java.io.*;

public class PcmCheck {
  public static String check(Context context,String name,String mime,int channels)throws Exception{
    Format f=new Format.Builder().setSampleMimeType(mime).setChannelCount(channels).setSampleRate(48000).build();
    FfmpegAudioDecoder decoder=new FfmpegAudioDecoder(f,4,4,65536,false);
    try(DataInputStream in=new DataInputStream(context.getAssets().open(name+".packets"))){
      int bytes=0;
      long stop=android.os.SystemClock.elapsedRealtime()+4000;
      for(int i=0;i<24;i++){
        DecoderInputBuffer b;
        while((b=decoder.dequeueInputBuffer())==null){
          if(android.os.SystemClock.elapsedRealtime()>stop)throw new IOException();
          Thread.sleep(2);
        }
        byte[] packet=new byte[in.readInt()];
        in.readFully(packet);
        b.ensureSpaceForWrite(packet.length);
        b.data.put(packet);b.flip();decoder.queueInputBuffer(b);
        SimpleDecoderOutputBuffer out;
        while((out=decoder.dequeueOutputBuffer())==null){
          if(android.os.SystemClock.elapsedRealtime()>stop)throw new IOException();
          Thread.sleep(2);
        }
        bytes+=out.data.remaining();
        out.release();
      }
      if(bytes==0||decoder.getChannelCount()!=channels||decoder.getEncoding()!=C.ENCODING_PCM_16BIT)throw new IOException();
      return decoder.getChannelCount()+" ch "+decoder.getSampleRate()+" Hz PCM16 "+bytes+" bytes";
    }finally{decoder.release();}
  }
}
