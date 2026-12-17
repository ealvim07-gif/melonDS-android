// Included inside melonDS::Platform by Android and the native regression test.
    static void lockMeasured(pthread_mutex_t* mutex) {
        auto* meter = SessionMeter::measuring;
        if (!meter) {
            pthread_mutex_lock(mutex);
            return;
        }
        if (pthread_mutex_trylock(mutex) == 0) return;
        const auto start = SessionMeter::ns();
        pthread_mutex_lock(mutex);
        meter->mutexNs += SessionMeter::ns()-start;
    }

    typedef struct
    {
        int val;
        int waiters;
        pthread_mutex_t mutex;
        pthread_cond_t cond;
    } AndroidSemaphore;

    typedef pthread_mutex_t AndroidMutex;

    Semaphore* Semaphore_Create()
    {
        AndroidSemaphore* semaphore = (AndroidSemaphore*) malloc(sizeof(AndroidSemaphore));
        pthread_mutex_init(&semaphore->mutex, NULL);
        pthread_condattr_t attr;
        pthread_condattr_init(&attr);
        pthread_condattr_setclock(&attr, CLOCK_MONOTONIC);
        pthread_cond_init(&semaphore->cond, &attr);
        pthread_condattr_destroy(&attr);
        semaphore->val = 0;
        semaphore->waiters = 0;
        return (Semaphore*) semaphore;
    }

    void Semaphore_Free(Semaphore* sema)
    {
        AndroidSemaphore* semaphore = (AndroidSemaphore*) sema;
        pthread_mutex_destroy(&semaphore->mutex);
        pthread_cond_destroy(&semaphore->cond);
        free(semaphore);
    }

    void Semaphore_Reset(Semaphore* sema)
    {
        AndroidSemaphore* semaphore = (AndroidSemaphore*) sema;
        lockMeasured(&semaphore->mutex);
        semaphore->val = 0;
        pthread_cond_broadcast(&semaphore->cond);
        pthread_mutex_unlock(&semaphore->mutex);
    }

    void Semaphore_Wait(Semaphore* sema)
    {
        AndroidSemaphore* semaphore = (AndroidSemaphore*) sema;
        lockMeasured(&semaphore->mutex);
        if (!semaphore->val) {
            auto* meter = SessionMeter::measuring;
            const auto start = meter ? SessionMeter::ns() : 0;
            ++semaphore->waiters;
            while (!semaphore->val)
                pthread_cond_wait(&semaphore->cond, &semaphore->mutex);
            --semaphore->waiters;
            if (meter) meter->semaphoreNs += SessionMeter::ns()-start;
        }

        semaphore->val--;
        pthread_mutex_unlock(&semaphore->mutex);
    }

    static thread_local unsigned timedOutWaits = 0;

    bool Semaphore_TryWait(Semaphore* sema, int timeout_ms)
    {
        AndroidSemaphore* semaphore = (AndroidSemaphore*) sema;
        lockMeasured(&semaphore->mutex);
        if (semaphore->val == 0 && timeout_ms > 0)
        {
            // pthread_cond_timedwait uses an absolute deadline on the condition clock.
            timespec deadline{};
            clock_gettime(CLOCK_MONOTONIC, &deadline);
            deadline.tv_sec += timeout_ms / 1000;
            deadline.tv_nsec += (timeout_ms % 1000) * 1000000L;
            deadline.tv_sec += deadline.tv_nsec / 1000000000L;
            deadline.tv_nsec %= 1000000000L;
            auto* meter = SessionMeter::measuring;
            const auto start = meter ? SessionMeter::ns() : 0;
            ++semaphore->waiters;
            while (semaphore->val == 0)
            {
                const int rc = pthread_cond_timedwait(&semaphore->cond, &semaphore->mutex, &deadline);
                if (rc == ETIMEDOUT && !semaphore->val) ++timedOutWaits;
                if (rc) break;
            }
            --semaphore->waiters;
            if (meter) meter->semaphoreNs += SessionMeter::ns()-start;
        }
        const bool result = semaphore->val > 0;
        if (result) --semaphore->val;
        pthread_mutex_unlock(&semaphore->mutex);
        return result;
    }

    void Semaphore_Post(Semaphore* sema, int count)
    {
        AndroidSemaphore* semaphore = (AndroidSemaphore*) sema;
        lockMeasured(&semaphore->mutex);
        semaphore->val += count;
        if (semaphore->waiters) {
            if (count == 1) pthread_cond_signal(&semaphore->cond);
            else pthread_cond_broadcast(&semaphore->cond);
        }
        pthread_mutex_unlock(&semaphore->mutex);
    }

    Mutex* Mutex_Create() {
        AndroidMutex* mutex = (AndroidMutex*) malloc(sizeof(AndroidMutex));
        pthread_mutex_init(mutex, nullptr);
        return (Mutex*) mutex;
    }

    void Mutex_Free(Mutex* mutex) {
        pthread_mutex_destroy((AndroidMutex*) mutex);
        free((AndroidMutex*) mutex);
    }

    void Mutex_Lock(Mutex* mutex) {
        lockMeasured((AndroidMutex*) mutex);
    }

    void Mutex_Unlock(Mutex* mutex) {
        pthread_mutex_unlock((AndroidMutex*) mutex);
    }

    bool Mutex_TryLock(Mutex* mutex) {
        return pthread_mutex_trylock((AndroidMutex*) mutex) == 0;
    }
