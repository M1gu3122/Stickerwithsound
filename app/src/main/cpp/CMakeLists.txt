cmake_minimum_required(VERSION 3.22.1)
project(sticker_webp_encoder LANGUAGES C CXX)

include(FetchContent)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "Build static libwebp dependencies" FORCE)
set(WEBP_LINK_STATIC ON CACHE BOOL "Link static libwebp dependencies" FORCE)
set(WEBP_BUILD_ANIM_UTILS OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_CWEBP OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_DWEBP OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_GIF2WEBP OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_IMG2WEBP OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_VWEBP OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_WEBPINFO OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_WEBPMUX OFF CACHE BOOL "Do not build libwebp tools" FORCE)
set(WEBP_BUILD_EXTRAS OFF CACHE BOOL "Do not build libwebp extras" FORCE)
set(WEBP_BUILD_LIBWEBPMUX ON CACHE BOOL "Build mux and demux APIs" FORCE)
set(WEBP_USE_THREAD OFF CACHE BOOL "Keep native build self-contained" FORCE)

# v1.5.0 is pinned to the immutable upstream commit, not a moving branch/tag.
FetchContent_Declare(libwebp
    GIT_REPOSITORY https://github.com/webmproject/libwebp.git
    GIT_TAG a4d7a715337ded4451fec90ff8ce79728e04126c
    GIT_SHALLOW FALSE
)
FetchContent_MakeAvailable(libwebp)

add_library(sticker_webp_encoder SHARED animated_webp_encoder.cpp)
target_compile_features(sticker_webp_encoder PRIVATE cxx_std_17)
target_compile_options(sticker_webp_encoder PRIVATE -Wall -Wextra -Werror)
target_link_libraries(sticker_webp_encoder PRIVATE libwebpmux webpdemux webp log)
