cmake_minimum_required(VERSION 3.22)
project(kw_app LANGUAGES CXX)

option(KW_JNI "Build the JNI library kw_mobile" OFF)
option(KW_TESTS "Build the C++ API test" ON)
set(JNI_INCLUDE_DIRS "" CACHE STRING "Directories with jni.h (desktop builds)")
set(KW_JNI_OUT "" CACHE PATH "Where to put kw_mobile (desktop builds)")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()

set(ENGINE ${CMAKE_CURRENT_SOURCE_DIR}/../../cpp)
set(CARDBOT_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../cardbot-framework/cpp)

add_library(kw_core STATIC kw_api.cpp)
target_include_directories(kw_core PUBLIC
    ${ENGINE}
    ${CARDBOT_DIR}/include
    ${CARDBOT_DIR}/third_party/ismcsolver/include
    ${CMAKE_CURRENT_SOURCE_DIR}
)
find_package(Threads REQUIRED)
target_link_libraries(kw_core PUBLIC Threads::Threads)
if(MSVC)
    target_compile_options(kw_core PRIVATE /O2 /EHsc)
else()
    target_compile_options(kw_core PRIVATE -O3)
endif()

if(KW_JNI)
    add_library(kw_mobile SHARED jni_kw.cpp)
    target_link_libraries(kw_mobile PRIVATE kw_core)
    if(JNI_INCLUDE_DIRS)
        target_include_directories(kw_mobile PRIVATE ${JNI_INCLUDE_DIRS})
    endif()
    if(KW_JNI_OUT)
        foreach(kind LIBRARY RUNTIME)
            set_target_properties(kw_mobile PROPERTIES ${kind}_OUTPUT_DIRECTORY ${KW_JNI_OUT})
            foreach(config DEBUG RELEASE RELWITHDEBINFO MINSIZEREL)
                set_target_properties(kw_mobile PROPERTIES ${kind}_OUTPUT_DIRECTORY_${config} ${KW_JNI_OUT})
            endforeach()
        endforeach()
    endif()
    if(ANDROID)
        find_library(log-lib log)
        target_link_libraries(kw_mobile PRIVATE ${log-lib})
    endif()
endif()

if(KW_TESTS AND NOT ANDROID)
    enable_testing()
    add_executable(kw_test_api test_kw_api.cpp)
    target_link_libraries(kw_test_api PRIVATE kw_core)
    add_test(NAME kw_api COMMAND kw_test_api)
endif()
