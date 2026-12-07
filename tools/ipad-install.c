// Установка .app поверх старой версии через MobileDevice.framework (то же, чем пользуется Finder).
#include <CoreFoundation/CoreFoundation.h>
#include <dlfcn.h>
#include <stdio.h>
#include <string.h>
typedef void* AMDev;
typedef struct { AMDev dev; unsigned msg; } Info;
static int (*Sub)(void(*)(Info*,void*),int,int,void*,void**);
static CFStringRef (*CopyId)(AMDev); static int (*Conn)(AMDev),(*IsPaired)(AMDev),(*Valid)(AMDev),(*Start)(AMDev),(*Stop)(AMDev),(*Disc)(AMDev);
static CFTypeRef (*CopyVal)(AMDev,CFStringRef,CFStringRef);
static int (*Install)(int,AMDev,CFURLRef,CFDictionaryRef,int(*)(CFDictionaryRef,int),int),(*Transfer)(int,AMDev,CFURLRef,CFDictionaryRef,int(*)(CFDictionaryRef,int),int);
static int (*Lookup)(AMDev,CFDictionaryRef,CFDictionaryRef*);
static CFStringRef (*ErrText)(int);
static const char *udid,*app;
static void err(const char*w,int r){char b[300]="";CFStringRef t=ErrText?ErrText(r):0;if(t)CFStringGetCString(t,b,300,kCFStringEncodingUTF8);printf("%s: 0x%x %s\n",w,r,b);}
static int cb(CFDictionaryRef d,int a){CFStringRef s=CFDictionaryGetValue(d,CFSTR("Status"));CFNumberRef p=CFDictionaryGetValue(d,CFSTR("PercentComplete"));int n=0;if(p)CFNumberGetValue(p,kCFNumberIntType,&n);char b[120]="";if(s)CFStringGetCString(s,b,120,kCFStringEncodingUTF8);static char last[120];if(strcmp(b,last)){strcpy(last,b);printf("  %d%% %s\n",n,b);fflush(stdout);}return 0;}
static void version(AMDev d){CFDictionaryRef r=0;CFTypeRef k[]={CFSTR("CFBundleIdentifier"),CFSTR("CFBundleDisplayName"),CFSTR("CFBundleVersion"),CFSTR("Path")};CFArrayRef at=CFArrayCreate(0,k,4,&kCFTypeArrayCallBacks);CFTypeRef ok[]={CFSTR("ReturnAttributes")},ov[]={at};CFDictionaryRef o=CFDictionaryCreate(0,ok,ov,1,&kCFTypeDictionaryKeyCallBacks,&kCFTypeDictionaryValueCallBacks);int e=Lookup(d,o,&r);if(e||!r){err("lookup",e);return;}CFDictionaryRef a=CFDictionaryGetValue(r,CFSTR("ru.fotofinish.remote"));if(a)CFShow(a);else printf("на iPad приложения нет\n");}
static void on(Info*i,void*c){if(i->msg!=1)return;char b[80];CFStringGetCString(CopyId(i->dev),b,80,kCFStringEncodingUTF8);if(strcmp(b,udid))return;
 int r=Conn(i->dev);if(r){err("connect",r);exit(1);}
 if(!IsPaired(i->dev)){printf("НЕ СОПРЯЖЁН: на iPad нужно нажать «Доверять этому компьютеру»\n");exit(2);}
 if((r=Valid(i->dev))){err("pairing",r);exit(2);}
 if((r=Start(i->dev))){err("session",r);exit(2);}
 printf("ДО: ");fflush(stdout);version(i->dev);
 if(app){CFURLRef u=CFURLCreateFromFileSystemRepresentation(0,(const UInt8*)app,strlen(app),true);
 CFTypeRef k[]={CFSTR("PackageType")},v[]={CFSTR("Developer")};CFDictionaryRef o=CFDictionaryCreate(0,k,v,1,&kCFTypeDictionaryKeyCallBacks,&kCFTypeDictionaryValueCallBacks);
 r=Transfer(0,i->dev,u,o,cb,0);if(r){err("transfer",r);exit(3);}
 r=Install(0,i->dev,u,o,cb,0);if(r){err("install",r);exit(3);}
 printf("УСТАНОВЛЕНО\nПОСЛЕ: ");fflush(stdout);version(i->dev);}
 Stop(i->dev);Disc(i->dev);exit(0);}
#define S(v,n) *(void**)&v=dlsym(h,n); if(!v){printf("нет %s\n",n);}
int main(int c,char**v){udid=v[1];app=c>2?v[2]:0;void*h=dlopen("/System/Library/PrivateFrameworks/MobileDevice.framework/MobileDevice",RTLD_NOW);if(!h)h=dlopen("/Library/Apple/System/Library/PrivateFrameworks/MobileDevice.framework/MobileDevice",RTLD_NOW);if(!h){printf("%s\n",dlerror());return 9;}
S(Sub,"AMDeviceNotificationSubscribe")S(CopyId,"AMDeviceCopyDeviceIdentifier")S(Conn,"AMDeviceConnect")S(IsPaired,"AMDeviceIsPaired")S(Valid,"AMDeviceValidatePairing")S(Start,"AMDeviceStartSession")S(Stop,"AMDeviceStopSession")S(Disc,"AMDeviceDisconnect")S(CopyVal,"AMDeviceCopyValue")S(Install,"AMDeviceSecureInstallApplication")S(Transfer,"AMDeviceSecureTransferPath")S(Lookup,"AMDeviceLookupApplications")S(ErrText,"AMDCopyErrorText")
void*n;Sub(on,0,0,0,&n);CFRunLoopRunInMode(kCFRunLoopDefaultMode,90,false);printf("iPad не появился\n");return 4;}
