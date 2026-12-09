cmake_minimum_required(VERSION 3.22.1)

project(darmixstudio LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_subdirectory(third_party/fluidsynth)

add_library(darmixstudio SHARED
        AudioEngine.cpp
        Dsp.cpp
        Limiter.cpp
        Loudness.cpp
        Reverb.cpp
        MatchEq.cpp
        Dereverb.cpp
        Punch.cpp
        Pitch.cpp
        Expander.cpp
        Effects.cpp
        Amp.cpp
        Guitar.cpp
        Bass.cpp
        Octave.cpp
        NoteNet.cpp
        NoteNetModel.cpp
        Instrument.cpp
        Backing.cpp
        Vocal.cpp
        TrackProcessor.cpp
        WavIO.cpp
        JniBridge.cpp)

target_compile_options(darmixstudio PRIVATE
        -O3
        -Wall
        -Wextra
        -fno-math-errno)

target_link_options(darmixstudio PRIVATE
        "-Wl,-z,max-page-size=16384")

target_link_libraries(darmixstudio
        oboe::oboe
        fluidsynth
        android
        log)
