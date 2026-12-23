#include <jni.h>
#include <libbluray/bluray.h>
#include <stdio.h>
#include <stdint.h>
#include <limits.h>
typedef struct { JNIEnv *env; jobject obj; jmethodID read; int calls,failed; } Reader;
// Synchronous title scan, all callback invocations on the calling JVM thread.
static int blocks(void *p,void *buf,int lba,int n) {
    Reader *r=p;
    JNIEnv *e=r->env;
    if(r->failed || lba<0 || n<=0 || n>INT_MAX/2048) return -1;
    ++r->calls;
    int len=n*2048;
    jbyteArray a=(*e)->NewByteArray(e,len);
    if(!a) {r->failed=1; return -1;}
    int got=(*e)->CallIntMethod(e,r->obj,r->read,(jlong)lba*2048,a);
    if(!(*e)->ExceptionCheck(e) && got==len) (*e)->GetByteArrayRegion(e,a,0,len,buf);
    else r->failed=1;
    (*e)->DeleteLocalRef(e,a);
    return r->failed ? -1:n;
}
#include <stdlib.h>
#include <dlfcn.h>
#include "clpi_data.h"
#include <libbluray/filesystem.h>
typedef struct { Reader r; BLURAY *bd; unsigned count; } Disc;
#define JNI(name) Java_dev_njzy_purevideo_player_Disc_##name
JNIEXPORT jlong JNICALL JNI(open)(JNIEnv *e,jobject self) {
    Disc *d=calloc(1,sizeof *d);
    if (!d) return 0;
    d->r=(Reader){e,(*e)->NewGlobalRef(e,self),(*e)->GetMethodID(e,(*e)->GetObjectClass(e,self),"readAt","(J[B)I")};
    d->bd=bd_init();
    if(d->bd && bd_open_stream(d->bd,&d->r,blocks) && (d->count=bd_get_titles(d->bd,TITLES_ALL,0))>0 && !d->r.failed)
        return (jlong)d;
    if(d->bd)bd_close(d->bd);
    (*e)->DeleteGlobalRef(e,d->r.obj);free(d);return 0;
}
JNIEXPORT jstring JNICALL JNI(scan)(JNIEnv *e,jobject self,Disc *d) {
    d->r.env=e;
    char *out=NULL;size_t len=0;
    FILE *f=open_memstream(&out,&len);
    if(!f)return NULL;
    int main=bd_get_main_title(d->bd);
    const BLURAY_DISC_INFO *di=bd_get_disc_info(d->bd);
    for(unsigned i=0;i<d->count && i<4096;i++){
        BLURAY_TITLE_INFO *t=bd_get_title_info(d->bd,i,0);
        if(!t)break;
        if(t->clip_count && t->duration){
            BLURAY_CLIP_INFO *c=t->clips;
            int stereo=di && di->content_exist_3D;
            if(stereo||t->mvc_base_view_r_flag){
                char path[64];
                snprintf(path,sizeof path,"BDMV/STREAM/SSIF/%.5s.ssif",c->clip_id);
                BD_FILE_H *ssif=bd_open_file_dec(d->bd,path);
                if(ssif){stereo=2;ssif->close(ssif);}
            }
            fprintf(f,"%u|%05u|%llu|%d|%d|",i,t->playlist,(unsigned long long)(t->duration/90),i==main,stereo);
            for(unsigned j=0;j<t->chapter_count;j++)fprintf(f,"%llu,",(unsigned long long)t->chapters[j].start/90);
            fputs("|",f);
            for(int p=0;p<2;p++){
                BLURAY_STREAM_INFO *s=p?c->pg_streams:c->audio_streams;
                for(int j=0;j<(p?c->pg_stream_count:c->audio_stream_count);j++)
                    fprintf(f,"%02x/%.3s ",s[j].coding_type,s[j].lang);
            }
            fputs("\n",f);
        }
        bd_free_title_info(t);
    }
    fclose(f);
    jstring result=(*e)->ExceptionCheck(e)?NULL:(*e)->NewStringUTF(e,out?out:"");
    free(out);return result;
}
JNIEXPORT jlong JNICALL JNI(select)(JNIEnv *e,jobject self,Disc *d,jint index,jlong pos){
    d->r.env=e;
    if(!bd_select_title(d->bd,index))return -1;
    if(pos<0 || (uint64_t)pos>=bd_get_title_size(d->bd))return -1;
    // libbluray 1.3 assumes an access-point table in nav_packet_search.
    // Do not pass an empty CPI to bd_seek. Bound linear fallback on damaged discs.
    int indexed=0;
    if(pos){
        BLURAY_TITLE_INFO *t=bd_get_title_info(d->bd,index,0);
        uint64_t end=0;
        for(unsigned i=0;t && i<t->clip_count;i++){
            end+=(uint64_t)t->clips[i].pkt_count*192;
            if((uint64_t)pos>=end)continue;
            CLPI_CL *cl=bd_get_clpi(d->bd,i);
            if(cl && cl->cpi.num_stream_pid && cl->cpi.entry){
                CLPI_EP_MAP_ENTRY *ep=cl->cpi.entry;
                indexed=ep->coarse && ep->fine && ep->num_ep_coarse>0 && ep->num_ep_fine>0;
                for(int j=0;indexed && j<ep->num_ep_coarse;j++){
                    int ref=ep->coarse[j].ref_ep_fine_id;
                    if(ref<0 || ref>=ep->num_ep_fine)indexed=0;
                }
            }
            if(cl)bd_free_clpi(cl);
            break;
        }
        if(t)bd_free_title_info(t);
        if(!indexed && pos>32*1024*1024)return -1;
    }
    int64_t at=indexed?bd_seek(d->bd,pos):0;
    if(at<0 || at>pos)return -1;
    char skip[6144];
    while(at<pos){
        int n=bd_read(d->bd,(unsigned char*)skip,pos-at>6144?6144:pos-at);
        if(n<=0)return -1;
        at+=n;
    }
    return bd_get_title_size(d->bd);
}
JNIEXPORT jint JNICALL JNI(pull)(JNIEnv *e,jobject self,Disc *d,jbyteArray a,jint off,jint size){
    d->r.env=e;
    unsigned char buf[61440];
    int n=bd_read(d->bd,buf,size>sizeof buf?sizeof buf:size);
    if(n>0 && !(*e)->ExceptionCheck(e))(*e)->SetByteArrayRegion(e,a,off,n,(jbyte*)buf);
    return n;
}
JNIEXPORT void JNICALL JNI(drop)(JNIEnv *e,jobject self,Disc *d){
    d->r.env=e;bd_close(d->bd);(*e)->DeleteGlobalRef(e,d->r.obj);free(d);
}
JNIEXPORT jint JNICALL JNI(mvcVersion)(JNIEnv *e,jobject self){
    void *lib=dlopen("libedge264mvc.so",RTLD_NOW);
    if(!lib)return 0;
    uint32_t (*version)(void)=dlsym(lib,"edge264mvc_api_version");
    int v=version?version():0;dlclose(lib);return v;
}
