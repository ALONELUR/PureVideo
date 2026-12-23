cmake_minimum_required(VERSION 3.22)
project(pure C CXX)

add_library(pure SHARED titles.c)
target_include_directories(pure PRIVATE include)
target_link_libraries(pure PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/libbluray.a ${CMAKE_CURRENT_SOURCE_DIR}/libudfread.a dl m)
target_link_options(pure PRIVATE "-Wl,-z,max-page-size=16384")

if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/ass_prebuilt/lib/libass.a")
    add_library(pureass SHARED pure_ass_jni.c)
    target_include_directories(pureass PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/ass_prebuilt/include")
    set_target_properties(pureass PROPERTIES LINKER_LANGUAGE CXX)
    target_link_libraries(
        pureass
        PRIVATE
        "${CMAKE_CURRENT_SOURCE_DIR}/ass_prebuilt/lib/libass.a"
        "${CMAKE_CURRENT_SOURCE_DIR}/ass_prebuilt/lib/libharfbuzz.a"
        "${CMAKE_CURRENT_SOURCE_DIR}/ass_prebuilt/lib/libfribidi.a"
        "${CMAKE_CURRENT_SOURCE_DIR}/ass_prebuilt/lib/libfreetype.a"
        jnigraphics
        z
        m
        log
    )
    target_link_options(pureass PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")
endif()
