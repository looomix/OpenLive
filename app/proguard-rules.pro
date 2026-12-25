# OpenLive release R8 规则。
# Media3（ExoPlayer / PlayerView）与 Room 的 AAR 自带 consumer rules，这里只保留应用自身的反射入口：
# - ViewModel 由 ViewModelProvider.Factory 显式构造，不依赖反射；
# - kotlinx.serialization 的 @Serializable 模型当前只用于结构定义，不参与运行时序列化。
# 保留行号便于崩溃栈定位，但隐藏源文件信息。
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile