#pragma once
#include <GLES3/gl3.h>
#include <cstring>
#include "SessionMeter.h"

// Owned by the emulation EGL context. Never wait for GPU completion.
class FrameGpuTimer {
    static constexpr GLenum elapsed = 0x88BF, disjoint = 0x8FBB, bits = 0x8864;
    bool checked = false, pending = false, invalid = false;
    GLuint query = 0;
    int64_t epoch = 0;
public:
    bool begin(SessionMeter::Player& meter) {
        const auto current = SessionMeter::benchmarkUntil.load();
        if (epoch != current) { release(); epoch = current; }
        if (!checked) {
            checked = true;
            GLint n = 0;
            glGetIntegerv(GL_NUM_EXTENSIONS, &n);
            for (GLint i=0; i<n; ++i) {
                auto ext = reinterpret_cast<const char*>(glGetStringi(GL_EXTENSIONS, i));
                if (!ext || std::strcmp(ext, "GL_EXT_disjoint_timer_query")) continue;
                GLint precision = 0;
                glGetQueryiv(elapsed, bits, &precision);
                if (precision >= 30) glGenQueries(1, &query);
                break;
            }
        }
        if (!query) return false;
        GLint lost = 0;
        glGetIntegerv(disjoint, &lost);
        if (pending) {
            invalid |= lost != 0;
            GLuint ready = 0;
            glGetQueryObjectuiv(query, GL_QUERY_RESULT_AVAILABLE, &ready);
            if (!ready) return false;
            GLuint ns = 0;
            glGetQueryObjectuiv(query, GL_QUERY_RESULT, &ns);
            if (!invalid && ns && ns < 1000000000u) {
                meter.gpuNs += ns;
                ++meter.gpuSamples;
            }
        }
        invalid = false;
        pending = false;
        glBeginQuery(elapsed, query);
        return true;
    }
    void end() {
        glEndQuery(elapsed);
        pending = true;
    }
    void release() {
        if (query) glDeleteQueries(1, &query);
        *this = {};
    }
};
