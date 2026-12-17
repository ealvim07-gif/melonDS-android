/*
    Copyright 2016-2022 melonDS team

    This file is part of melonDS.

    melonDS is free software: you can redistribute it and/or modify it under
    the terms of the GNU General Public License as published by the Free
    Software Foundation, either version 3 of the License, or (at your option)
    any later version.

    melonDS is distributed in the hope that it will be useful, but WITHOUT ANY
    WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
    FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

    You should have received a copy of the GNU General Public License along
    with melonDS. If not, see http://www.gnu.org/licenses/.
*/

#include <stdio.h>
#include <string.h>

#include "SaveManager.h"
#include "SessionMeter.h"
#include <cstdio>
#include <unistd.h>
#include <cstring>
#include "Platform.h"

SaveManager::SaveManager(std::string path, bool atomicSave, int player) : PlayerId(player), AtomicSave(atomicSave)
{
    SecondaryBuffer = nullptr;
    SecondaryBufferLength = 0;
    SecondaryBufferLock = Platform::Mutex_Create();

    Running = false;

    Path = path;

    Buffer = nullptr;
    Length = 0;
    FlushRequested = false;

    FlushVersion = 0;
    PreviousFlushVersion = 0;
    TimeAtLastFlushRequest = 0;

    if (!path.empty())
    {
        Running = true;
        Thread = Platform::Thread_Create(std::bind(&SaveManager::run, this));
    }
}

SaveManager::~SaveManager()
{
    if (Running)
    {
        Running = false;
        Platform::Thread_Wait(Thread);
        CheckFlush();
        FlushSecondaryBuffer();
    }

    SecondaryBuffer = nullptr;

    Platform::Mutex_Free(SecondaryBufferLock);
    if (Thread) Platform::Thread_Free(Thread);

    Buffer = nullptr;
}

std::string SaveManager::GetPath()
{
    return Path;
}

void SaveManager::SetPath(std::string path, bool reload)
{
    Path = path;

    if (reload)
    {
        FileHandle* f = Platform::OpenFile(Path, FileMode::Read);
        if (f)
        {
            if (u32 length = Platform::FileLength(f); length != Length)
            { // If the new file is a different size, we need to re-allocate the buffer.
                Length = length;
                Buffer = std::make_unique<u8[]>(Length);
            }

            FileRead(Buffer.get(), 1, Length, f);
            CloseFile(f);
        }
    }
    else
        FlushRequested = true;
}

void SaveManager::RequestFlush(const u8* savedata, u32 savelen, u32 writeoffset, u32 writelen)
{
    if (Length != savelen)
    {
        Length = savelen;
        Buffer = std::make_unique<u8[]>(Length);

        memcpy(Buffer.get(), savedata, Length);
    }
    else
    {
        if ((writeoffset+writelen) > savelen)
        {
            u32 len = savelen - writeoffset;
            memcpy(&Buffer[writeoffset], &savedata[writeoffset], len);
            len = writelen - len;
            if (len > savelen) len = savelen;
            memcpy(&Buffer[0], &savedata[0], len);
        }
        else
        {
            memcpy(&Buffer[writeoffset], &savedata[writeoffset], writelen);
        }
    }

    FlushRequested = true;
}

void SaveManager::CheckFlush()
{
    if (!FlushRequested) return;

    Platform::Mutex_Lock(SecondaryBufferLock);

    Log(LogLevel::Info, "SaveManager: Flush requested\n");

    if (SecondaryBufferLength != Length)
    {
        SecondaryBufferLength = Length;
        SecondaryBuffer = std::make_unique<u8[]>(SecondaryBufferLength);
    }

    memcpy(SecondaryBuffer.get(), Buffer.get(), Length);

    FlushRequested = false;
    FlushVersion++;
    TimeAtLastFlushRequest = time(nullptr);

    Platform::Mutex_Unlock(SecondaryBufferLock);
}

void SaveManager::run()
{
    for (;;)
    {
        Platform::Sleep(100000);

        if (!Running) return;

        // We debounce for two seconds after last flush request to ensure that writing has finished.
        const time_t lastRequest = TimeAtLastFlushRequest.load();
        if (lastRequest == 0 || difftime(time(nullptr), lastRequest) < 2)
        {
            continue;
        }

        FlushSecondaryBuffer();
    }
}

void SaveManager::FlushSecondaryBuffer(u8* dst, u32 dstLength)
{
    Platform::Mutex_Lock(SecondaryBufferLock);
    if (!SecondaryBuffer || (!dst && !NeedsFlush()) || (dst && dstLength < SecondaryBufferLength))
    {
        Platform::Mutex_Unlock(SecondaryBufferLock);
        return;
    }
    if (dst)
    {
        memcpy(dst, SecondaryBuffer.get(), SecondaryBufferLength);
    }
    else
    {
        // Only private filesystem saves support atomic replacement. SAF URIs
        // retain the existing provider path and never go through rename().
        const std::string target = AtomicSave ? Path + ".tmp" : Path;
        FileHandle* f = Platform::OpenFile(target, FileMode::Write);
        bool complete = false;
        if (f)
        {
            complete = FileWrite(SecondaryBuffer.get(), SecondaryBufferLength, 1, f) == 1;
            if (complete && AtomicSave) {
                // PlatformAndroid and the host harness both wrap stdio FILEs.
                auto* stream = reinterpret_cast<FILE*>(f);
                complete = fflush(stream) == 0 && fsync(fileno(stream)) == 0;
            }
            complete = CloseFile(f) && complete;
        }
        if (complete && AtomicSave)
            complete = std::rename(target.c_str(), Path.c_str()) == 0;
        if (PlayerId >= 0) {
            auto& stats = SessionMeter::player[PlayerId];
            if (complete) ++stats.writes; else ++stats.errors;
        }
        if (!complete)
        {
            if (AtomicSave) std::remove(target.c_str());
            Log(LogLevel::Error, "SaveManager: write failed, retaining pending version");
            Platform::Mutex_Unlock(SecondaryBufferLock);
            return;
        }
    }
    PreviousFlushVersion = FlushVersion;
    TimeAtLastFlushRequest = 0;
    Platform::Mutex_Unlock(SecondaryBufferLock);
}

// Called only at a frame boundary while the producer is parked. The worker
// serializes flushes with us, including the check for a pending version.
bool SaveManager::FlushAndVerify(const u8* data, u32 size)
{
    if (!data || !size) return false;
    CheckFlush();
    FlushSecondaryBuffer();
    Platform::Mutex_Lock(SecondaryBufferLock);
    bool ok = !NeedsFlush();
    FileHandle* file = ok ? Platform::OpenFile(Path, FileMode::Read) : nullptr;
    ok = file && Platform::FileLength(file) == size;
    u8 block[4096];
    for (u32 pos = 0; ok && pos < size; )
    {
        const u32 count = size - pos > sizeof(block) ? sizeof(block) : size - pos;
        ok = FileRead(block, 1, count, file) == count && memcmp(data + pos, block, count) == 0;
        pos += count;
    }
    if (file) CloseFile(file);
    Platform::Mutex_Unlock(SecondaryBufferLock);
    return ok;
}

bool SaveManager::NeedsFlush()
{
    return FlushVersion != PreviousFlushVersion;
}
