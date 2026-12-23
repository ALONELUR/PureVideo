package dev.njzy.purevideo.player;
import java.io.*;
import java.nio.file.*;
import java.util.*;
class Disc {
  private final RandomAccessFile iso;
  Disc(String path)throws Exception{iso=new RandomAccessFile(path,"r");}
  public int readAt(long pos,byte[] bytes)throws IOException{
    iso.seek(pos);iso.readFully(bytes);return bytes.length;
  }
  native long open();
  native String scan(long ptr);
  native long select(long ptr,int index,long offset);
  native int pull(long ptr,byte[] b,int offset,int size);
  native void drop(long ptr);
  public static void main(String[] args)throws Exception{
    System.load(args[0]);
    Disc d=new Disc(args[1]);
    long p=d.open();
    if(p==0)throw new AssertionError("open");
    try{
      String titles=d.scan(p);
      if(!titles.contains("|00002|")||titles.lines().count()!=2)throw new AssertionError("titles");
      System.out.println(titles);
      int index=Integer.parseInt(titles.lines().filter(s->s.contains("|00002|")).findFirst().get().split("[|]")[0]);
      byte[] expected=Files.readAllBytes(Path.of(args[2]));
      for(int start:new int[]{0,192*101}){
        long size=d.select(p,index,start);
        if(size!=expected.length)throw new AssertionError("size "+size+" vs "+expected.length);
        byte[] buf=new byte[61440];
        int total=start;
        for(int n;(n=d.pull(p,buf,0,buf.length))>0;){
          if(!Arrays.equals(buf,0,n,expected,total,total+n))throw new AssertionError("packet mismatch at "+total+" + "+Arrays.mismatch(buf,0,n,expected,total,total+n)+" chunk "+n);
          total+=n;
        }
        if(total!=size)throw new AssertionError("truncated at "+total);
        System.out.println("M2TS verified bytes="+(total-start)+" offset="+start);
      }
    }finally{d.drop(p);d.iso.close();}
  }
}
