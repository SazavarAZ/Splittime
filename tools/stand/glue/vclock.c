// Виртуальное время для Date() приложения: подменяем часы реального времени (монотонные — настоящие, их ждёт Dispatch).
#define _GNU_SOURCE
#include <time.h>
#include <sys/time.h>
#include <dlfcn.h>
double vclock_now = 1797000000.0;   // секунды Unix
int vclock_on = 1;
static int (*real_cg)(clockid_t, struct timespec*) = 0;
int clock_gettime(clockid_t id, struct timespec* ts) {
  if (vclock_on && (id == CLOCK_REALTIME || id == CLOCK_REALTIME_COARSE)) { ts->tv_sec = (time_t)vclock_now; ts->tv_nsec = (long)((vclock_now - (double)ts->tv_sec) * 1e9); return 0; }
  if (!real_cg) real_cg = dlsym(RTLD_NEXT, "clock_gettime");
  return real_cg(id, ts);
}
int gettimeofday(struct timeval* tv, void* tz) {
  if (vclock_on) { tv->tv_sec = (time_t)vclock_now; tv->tv_usec = (long)((vclock_now - (double)tv->tv_sec) * 1e6); return 0; }
  struct timespec ts; clock_gettime(CLOCK_REALTIME, &ts); tv->tv_sec = ts.tv_sec; tv->tv_usec = ts.tv_nsec / 1000; return 0;
}
void vclock_set(double t) { vclock_now = t; }
void vclock_advance(double dt) { vclock_now += dt; }
