package com.fengkao.timetable.data.update

/** 待更新的版本信息（来源：坚果云 update.txt） */
data class UpdateInfo(
    /** 版本号，如 1.0.1 */
    val version: String,
    /** 标题，如「泥工 1.0.1」 */
    val title: String,
    /** 更新说明正文 */
    val notes: String,
    /** 点「跳转浏览器更新」时复制并打开的地址 */
    val pageUrl: String,
    /** 直连安装包地址（有就优先，坚果云模式为 null） */
    val apkUrl: String?,
    /** 是否比当前安装的版本新 */
    val newer: Boolean,
    /** 是否强制更新（来自坚果云 update.txt 的 force 变量，缺省 false） */
    val force: Boolean = false,
)
