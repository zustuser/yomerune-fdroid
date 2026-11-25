# R8 rules of the release build.

# kuromoji reads its dictionary files from the jar with the class loader and builds its classes by name: keep the library as it is
-keep class com.atilika.kuromoji.** { *; }
-dontwarn com.atilika.kuromoji.**

# the accessibility service, the activities and the views the manifest and the layouts name are kept by AGP's generated rules;
# line numbers stay readable in a crash report
-keepattributes SourceFile,LineNumberTable
