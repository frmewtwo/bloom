cmake_minimum_required(VERSION 3.22.1)
project(bloom_discord_bridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_library(log-lib log)

add_library(discord_partner_sdk SHARED IMPORTED)
set_target_properties(discord_partner_sdk PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libdiscord_partner_sdk.so"
)

add_library(bloom_discord_bridge SHARED
    bloom_discord_bridge.cpp
)

target_include_directories(bloom_discord_bridge
    PRIVATE
        "${CMAKE_CURRENT_SOURCE_DIR}/include"
)

target_link_libraries(bloom_discord_bridge
    PRIVATE
        discord_partner_sdk
        ${log-lib}
)

target_link_options(bloom_discord_bridge
    PRIVATE
        "-Wl,-z,max-page-size=16384"
)
