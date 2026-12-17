package com.localmusic.asmr.core.error

/**
 * 全工程唯一的一组用户可见错误（TDD §11.9 / §14）。
 *
 * 之前是三套各说各话：`LocalMessage`、`OnlineError`、以及详情页里的字符串字面量
 * `"NETWORK"` / `"SERVER"`。同一种「断网」在三处能写出三种文案，所以统一到这里，
 * **文案只在 `ErrorMessages` 里映射一次**，ViewModel 只负责给出枚举。
 *
 * 新增枚举必须同步补两处：`ErrorMessages.resOf` 与 `ErrorMessagesTest`，否则测试会红。
 */
enum class ErrorCode {
    /** 断网、超时、代理没通 */
    NETWORK,

    /** 5xx、JSON 解析失败、以及识别不出的异常 */
    SERVER,

    /** 429：接口限流 */
    RATE_LIMITED,

    /** 404：作品/音轨不存在（TDD §14 的「API 4xx 不换镜像，直接抛」） */
    NOT_FOUND,

    /** 401 / 419：站点要求登录（P4 风险，先备好文案） */
    AUTH_REQUIRED,

    /** SAF 授权被系统回收 */
    PERMISSION_LOST,

    /** 目录被删或移走 */
    FOLDER_MISSING,

    /** 本地读取失败（provider 抛异常且目录还在） */
    LOAD_FAILED,

    /** 在线音轨的候选地址全部播不了 */
    SOURCES_EXHAUSTED,

    /** Android 13+ 通知权限被拒：播放照常，只是看不到通知栏控制 */
    NOTIFICATION_DENIED,

    /** 下载前空间校验没过：内部存储剩余不足清单体积的 2 倍（源文件 + zip 峰值） */
    NO_SPACE,

    /** 文件下载失败：连不上、长度不符、.part 校验不过 */
    DOWNLOAD_FAILED,

    /** 写不进用户选的目标位置（SAF 输出流出错、目标卷满了） */
    SAVE_FAILED,
}
