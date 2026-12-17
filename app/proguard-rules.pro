# R8 保留策略（decisions/010）
#
# 唯一目的：**别把 Gson 反射要用的类名/字段名裁掉或混淆**。
# debug 全绿而 release 在线功能整体失效，第一现场就是这几行缺失（父计划 B6）。

# 1) 网络 DTO：字段名就是 JSON key，既不能混淆也不能裁剪
#    代码里已有 @Keep，这里是第二条保险——两条任一生效即可（decisions/010 结论 3）
-keep class com.localmusic.asmr.data.remote.dto.** { *; }

# 2) Retrofit 靠泛型签名还原返回类型，注解决定请求方法与参数
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*

# 3) Retrofit 接口方法（@GET/@POST/@Query 这些注解在运行时被读）
-keep,allowoptimization,allowshrinking interface * {
    @retrofit2.http.* <methods>;
}

# 4) 依赖自带的规则已经覆盖大部分，这里只压掉「找不到可选依赖」的编译期告警
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn javax.annotation.**
