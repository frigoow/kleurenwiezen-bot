cmake_minimum_required(VERSION 3.16)
project(kleurenwiezen LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()

option(KW_BUILD_TESTS "Build C++ unit tests" ON)
option(KW_PYTHON "Build pybind11 Python extension module" OFF)

# Link shared cardbot-framework (header-only C++17)
set(CARDBOT_TESTS OFF CACHE BOOL "" FORCE)
set(CARDBOT_PYTHON OFF CACHE BOOL "" FORCE)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../cardbot-framework/cpp cardbot)

add_library(kw_engine INTERFACE)
target_include_directories(kw_engine INTERFACE ${CMAKE_CURRENT_SOURCE_DIR})
target_link_libraries(kw_engine INTERFACE cardbot)

if(CMAKE_CXX_COMPILER_ID MATCHES "GNU|Clang")
    target_compile_options(kw_engine INTERFACE -Wall -Wextra)
endif()

add_executable(kw_duel tools/duel.cpp)
target_link_libraries(kw_duel PRIVATE kw_engine)

if(KW_BUILD_TESTS)
    enable_testing()
    foreach(t test_rules test_auction test_sampler test_search)
        add_executable(kw_${t} tests/${t}.cpp)
        target_link_libraries(kw_${t} PRIVATE kw_engine)
        add_test(NAME ${t} COMMAND kw_${t})
    endforeach()
endif()
