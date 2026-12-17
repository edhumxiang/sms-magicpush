# 混淆规则（v3：R8 minify 已开启，规则需精确、勿 keep 整个包）

# 序列化已改用系统 org.json（无反射），数据类无需 keep；
# 四大组件由 AndroidManifest 声明，AGP 自动生成 keep 规则，无需重复
