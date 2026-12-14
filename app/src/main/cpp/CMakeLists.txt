cmake_minimum_required(VERSION 3.22.1)
project(retrohub_display LANGUAGES CXX)
add_library(retrohub_display SHARED display.cpp)
target_compile_features(retrohub_display PRIVATE cxx_std_17)
target_compile_options(retrohub_display PRIVATE -Wall -Wextra -Werror)
target_link_libraries(retrohub_display PRIVATE dl)
target_link_options(retrohub_display PRIVATE "-Wl,-z,max-page-size=16384")

# Frontend for cores that render with Vulkan (see vk_host.cpp). The libretro headers are third-party code.
add_library(retrohub_vk SHARED vk_host.cpp)
target_compile_features(retrohub_vk PRIVATE cxx_std_17)
target_compile_definitions(retrohub_vk PRIVATE VK_USE_PLATFORM_ANDROID_KHR)
target_include_directories(retrohub_vk SYSTEM PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/libretro)
# Vulkan structures are written as `{VK_STRUCTURE_TYPE_...}`: the other fields are zero on purpose.
target_compile_options(retrohub_vk PRIVATE -Wall -Wextra -Werror -Wno-missing-field-initializers)
target_link_libraries(retrohub_vk PRIVATE vulkan android aaudio log dl)
target_link_options(retrohub_vk PRIVATE "-Wl,-z,max-page-size=16384")
