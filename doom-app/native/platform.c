/* DoomGeneric Android E-Ink backend; GPL-2.0-or-later. */
#include <jni.h>
#include <pthread.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <time.h>
#include <android/log.h>
#include "doomgeneric.h"
#define PIXELS (DOOMGENERIC_RESX*DOOMGENERIC_RESY)
#define Q 256
static pthread_mutex_t lock=PTHREAD_MUTEX_INITIALIZER;
static uint32_t frame[PIXELS];
static unsigned seq=0, head=0, tail=0;
static unsigned short keys[Q];
static int held[256];
static int paused=0;
static uint64_t last_real=0, game_clock100=0;
static int speed_percent=100;
static uint64_t millis(void) { struct timespec ts; clock_gettime(CLOCK_MONOTONIC,&ts); return (uint64_t)ts.tv_sec*1000+ts.tv_nsec/1000000; }
static void advance_clock(void){uint64_t t=millis();if(last_real&&!paused)game_clock100+=(t-last_real)*speed_percent;last_real=t;}
void DG_Init(void) { pthread_mutex_lock(&lock); last_real=millis();game_clock100=0;pthread_mutex_unlock(&lock); }
void DG_DrawFrame(void) {
 pthread_mutex_lock(&lock);
 for(size_t i=0;i<PIXELS;i++){ uint32_t p=DG_ScreenBuffer[i]; unsigned y=(77*((p>>16)&255)+150*((p>>8)&255)+29*(p&255))>>8; frame[i]=0xff000000u|(y<<16)|(y<<8)|y; }
 ++seq; pthread_mutex_unlock(&lock);
}
uint32_t DG_GetTicksMs(void) { pthread_mutex_lock(&lock);advance_clock();uint32_t t=(uint32_t)(game_clock100/100+1);pthread_mutex_unlock(&lock);return t; }
void DG_SleepMs(uint32_t ms) { usleep((ms>100?100:ms)*1000); for(;;){pthread_mutex_lock(&lock);int p=paused;pthread_mutex_unlock(&lock);if(!p)break;usleep(30000);} }
int DG_GetKey(int *pressed,unsigned char *key) {pthread_mutex_lock(&lock); if(head==tail){pthread_mutex_unlock(&lock);return 0;} unsigned short v=keys[tail++%Q];*pressed=v>>8;*key=v&255;pthread_mutex_unlock(&lock);return 1;}
void DG_SetWindowTitle(const char *title) { __android_log_print(ANDROID_LOG_INFO,"DoomTolino","%s",title); }
JNIEXPORT void JNICALL Java_de_dennis_doomtolino_DoomActivity_nativeStart(JNIEnv *env,jclass c,jstring wad,jstring home) {
 const char *w=(*env)->GetStringUTFChars(env,wad,0), *h=(*env)->GetStringUTFChars(env,home,0); 
 char *argv[]={"doom", "-iwad",strdup(w),"-configdir",strdup(h),"-nosound","-nomusic","-nomouse",NULL};
 (*env)->ReleaseStringUTFChars(env,wad,w);(*env)->ReleaseStringUTFChars(env,home,h);
 doomgeneric_Create(8,argv);
 for(;;){DG_SleepMs(1);doomgeneric_Tick();}
}
static void enqueue(int key,int down){ if(key<0||key>255||held[key]==down)return; held[key]=down; if(head-tail>=Q)tail=head-Q+1;keys[head++%Q]=(down<<8)|key; }
JNIEXPORT void JNICALL Java_de_dennis_doomtolino_DoomActivity_nativeKey(JNIEnv *env,jclass c,jint key,jboolean down){pthread_mutex_lock(&lock);enqueue(key,!!down);pthread_mutex_unlock(&lock);}
JNIEXPORT void JNICALL Java_de_dennis_doomtolino_DoomActivity_nativeRelease(JNIEnv *env,jclass c){pthread_mutex_lock(&lock);for(int i=0;i<256;i++)if(held[i])enqueue(i,0);pthread_mutex_unlock(&lock);}
JNIEXPORT void JNICALL Java_de_dennis_doomtolino_DoomActivity_nativePause(JNIEnv *env,jclass c,jboolean stop){pthread_mutex_lock(&lock);advance_clock();paused=!!stop;pthread_mutex_unlock(&lock);}
JNIEXPORT void JNICALL Java_de_dennis_doomtolino_DoomActivity_nativeSpeed(JNIEnv *env,jclass c,jint percent){pthread_mutex_lock(&lock);advance_clock();speed_percent=percent<50?50:percent>100?100:percent;pthread_mutex_unlock(&lock);}
JNIEXPORT jint JNICALL Java_de_dennis_doomtolino_DoomActivity_nativeFrame(JNIEnv *env,jclass c,jintArray out,jint last){pthread_mutex_lock(&lock);unsigned s=seq;if(s!=(unsigned)last&&s!=0)(*env)->SetIntArrayRegion(env,out,0,PIXELS,(jint*)frame);pthread_mutex_unlock(&lock);return (jint)s;}
