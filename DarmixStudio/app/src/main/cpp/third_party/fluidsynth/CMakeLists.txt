cmake_minimum_required(VERSION 3.22.1)
file(GLOB FLUID_C_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/src/*/*.c)
file(GLOB FLUID_CXX_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/src/*/*.cpp)
add_library(fluidsynth SHARED ${FLUID_C_SOURCES} ${FLUID_CXX_SOURCES})
target_compile_definitions(fluidsynth PRIVATE HAVE_CONFIG_H FLUIDSYNTH_DLL_EXPORTS)
target_compile_options(fluidsynth PRIVATE -O2 -w)
target_link_options(fluidsynth PRIVATE "-Wl,-z,max-page-size=16384")
target_compile_features(fluidsynth PRIVATE cxx_std_17)
set_target_properties(fluidsynth PROPERTIES C_STANDARD 99 C_VISIBILITY_PRESET default)
target_include_directories(fluidsynth
    PUBLIC ${CMAKE_CURRENT_SOURCE_DIR}/include
    PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}
            ${CMAKE_CURRENT_SOURCE_DIR}/src
            ${CMAKE_CURRENT_SOURCE_DIR}/src/bindings
            ${CMAKE_CURRENT_SOURCE_DIR}/src/drivers
            ${CMAKE_CURRENT_SOURCE_DIR}/src/midi
            ${CMAKE_CURRENT_SOURCE_DIR}/src/rvoice
            ${CMAKE_CURRENT_SOURCE_DIR}/src/sfloader
            ${CMAKE_CURRENT_SOURCE_DIR}/src/synth
            ${CMAKE_CURRENT_SOURCE_DIR}/src/utils
            ${CMAKE_CURRENT_SOURCE_DIR}/src/gentables
            ${CMAKE_CURRENT_SOURCE_DIR}/gcem/include)
if(ANDROID)
    target_link_libraries(fluidsynth PRIVATE log m)
else()
    target_link_libraries(fluidsynth PRIVATE m pthread)
endif()
