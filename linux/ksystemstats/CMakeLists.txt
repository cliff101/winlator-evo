# The GPU plugin of ksystemstats (KSYSTEMSTATS_SOURCE) with LinuxAdrenoGpu, built on its own
cmake_minimum_required(VERSION 3.16)
project(ksystemstats_plugin_gpu)

find_package(ECM REQUIRED NO_MODULE)
set(CMAKE_MODULE_PATH ${ECM_MODULE_PATH})
include(KDEInstallDirs)
include(KDECMakeSettings)
include(KDECompilerSettings NO_POLICY_SCOPE)
include(ECMQtDeclareLoggingCategory)

find_package(Qt6 REQUIRED COMPONENTS Core)
find_package(KF6 REQUIRED COMPONENTS CoreAddons I18n)
find_package(KSysGuard REQUIRED)
find_package(UDev REQUIRED)

add_definitions(-DQT_NO_URL_CAST_FROM_STRING -DQT_USE_QSTRINGBUILDER -DTRANSLATION_DOMAIN=\"ksystemstats_plugins\")

set(GPU ${KSYSTEMSTATS_SOURCE}/plugins/gpu)
include_directories(${GPU} ${CMAKE_CURRENT_SOURCE_DIR} ${CMAKE_CURRENT_BINARY_DIR})
configure_file(${GPU}/IntelHelperLocation.h.cmake IntelHelperLocation.h)

add_library(ksystemstats_plugin_gpu MODULE
    ${GPU}/GpuPlugin.cpp ${GPU}/GpuBackend.cpp ${GPU}/GpuDevice.cpp ${GPU}/AllGpus.cpp ${GPU}/LinuxBackend.cpp
    ${GPU}/LinuxAmdGpu.cpp ${GPU}/LinuxIntelGpu.cpp ${GPU}/LinuxNvidiaGpu.cpp ${GPU}/NvidiaGpu.cpp ${GPU}/NvidiaSmiProcess.cpp
    LinuxAdrenoGpu.cpp)
target_link_libraries(ksystemstats_plugin_gpu Qt::Core KF6::CoreAddons KF6::I18n KSysGuard::SystemStats UDev::UDev sensors)

ecm_qt_declare_logging_category(ksystemstats_plugin_gpu HEADER debug.h
    IDENTIFIER KSYSTEMSTATS_GPU
    CATEGORY_NAME org.kde.ksystemstats.gpu
    DESCRIPTION "KSystemStats GPU Plugin"
    EXPORT KSYSTEMSTATS
)
