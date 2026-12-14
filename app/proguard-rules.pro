# R8 已开启混淆与资源压缩。
# 本项目全部通过 findViewById / 显式类引用访问，没有反射、没有 @Keep 需求，
# 因此沿用 AGP 默认规则即可；仅在需要排查崩溃栈时再补 -keep 规则。

# 崩溃栈保留可读的文件名，行号直接裁掉以减小体积
-renamesourcefileattribute SourceFile
-dontwarn org.jetbrains.annotations.**
