# Keep Apache Commons Compress & XZ classes used reflectively
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-keep class net.lingala.zip4j.** { *; }
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn org.apache.commons.compress.harmony.**
