# LuaJ is a pure-Java Lua interpreter that loads its standard libraries (Bit32Lib, StringLib,
# TableLib, ...) through reflection. The release optimizer cannot see those references, so the
# whole runtime has to be kept; without this the release APK crashes with a NoClassDefFoundError
# on an obfuscated inner class such as org.luaj.vm2.lib.Bit32Lib$Bit32LibI.
-keep class org.luaj.** { *; }
-keepclassmembers class org.luaj.** { *; }
-dontwarn org.luaj.**
