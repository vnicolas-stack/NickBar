cmake_minimum_required(VERSION 3.22.1)
project(nickbar_discord LANGUAGES CXX)

set(DISCORD_SDK "${CMAKE_CURRENT_SOURCE_DIR}/discord-sdk")
add_library(discord_partner_sdk SHARED IMPORTED)
set_target_properties(discord_partner_sdk PROPERTIES
    IMPORTED_LOCATION "${DISCORD_SDK}/libs/${ANDROID_ABI}/libdiscord_partner_sdk.so"
    INTERFACE_INCLUDE_DIRECTORIES "${DISCORD_SDK}/include"
)

add_library(nickbar_discord SHARED nickbar_discord.cpp)
target_link_options(nickbar_discord PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
)

find_library(log-lib log)
target_link_libraries(nickbar_discord PRIVATE discord_partner_sdk ${log-lib})
