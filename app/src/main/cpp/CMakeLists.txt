cmake_minimum_required(VERSION 3.22.1)
project(bloom_discord_bridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(discord_partner_sdk REQUIRED CONFIG)
find_library(log-lib log)

add_library(bloom_discord_bridge SHARED
    bloom_discord_bridge.cpp
)

target_link_libraries(bloom_discord_bridge
    PRIVATE
        discord_partner_sdk::discord_partner_sdk
        ${log-lib}
)

target_link_options(bloom_discord_bridge
    PRIVATE
        "-Wl,-z,max-page-size=16384"
)
