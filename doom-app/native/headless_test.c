/* GPL-2.0-or-later: host integration test for classic Doom engine. */
#include <stdint.h>
#include <stdio.h>
#include <time.h>
#include <unistd.h>
#include <stdlib.h>
#include "doomgeneric.h"
#include "doomkeys.h"
static unsigned frames, distinct; static uint64_t previous; static unsigned ticks, inputAt=0; static int next=0;
void DG_Init(void){}
void DG_DrawFrame(void){uint64_t h=1469598103934665603ull;for(int i=0;i<320*200;i++)h=(h^(DG_ScreenBuffer[i]&0xffffffu))*1099511628211ull;if(h!=previous)distinct++;previous=h;frames++;}
void DG_SleepMs(uint32_t ms){ticks+=ms?ms:1;}
uint32_t DG_GetTicksMs(void){return ++ticks;}
int DG_GetKey(int *pressed,unsigned char *key){if(frames>=inputAt&&next==0){*pressed=1;*key=KEY_UPARROW;next=1;return 1;}if(frames>=inputAt+30&&next==1){*pressed=0;*key=KEY_UPARROW;next=2;return 1;}return 0;}
void DG_SetWindowTitle(const char *title){printf("TITLE: %s\n",title);}
int main(int argc,char **argv){if(argc!=3)return 1; inputAt=20;char *args[]={"doom","-iwad",argv[1],"-configdir",argv[2],"-warp","1","1","-skill","2","-nosound","-nomusic","-nomouse",NULL};doomgeneric_Create(13,args);for(int i=0;i<125;i++){ticks+=30;doomgeneric_Tick();}printf("Frames: %u; differing frames: %u; input events: %d\n",frames,distinct,next);return frames>100&&distinct>8&&next==2?0:2;}
