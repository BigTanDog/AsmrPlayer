pluginManagement {
    repositories {
        google()
        maven("https://maven.aliyun.com/repository/public")
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 阿里云 Central 镜像（实测 8 MB/s，直连 repo1 只有 100 KB/s）
        maven("https://maven.aliyun.com/repository/public")
        // Google Maven 直连实测 0.15s，比镜像还快，放在前面
        google()
        mavenCentral()
    }
}

rootProject.name = "AsmrPlayer"
include(":app")
