# DERLEME GEÇMİŞİ

`python3 scripts/build_digest.py` ile üretilir. **Elle düzenlemeyin.**

Amaç: build hatalarını sohbet bağlamından ve GitHub'ın saklama süresinden
bağımsız tutmak. Bir hata tekrar çıkarsa burada aranır.

## 2026-11-20 03:34 — son 5 koşu
Tüm koşular başarılı. Hata kaydı yok.

## 2026-11-30 15:33 — son 30 koşu
### ❌ Ozel Guard · failure · 2026-11-30 15:12 · `compile-check/f3-timeline`

fix(F7): ok = isci var VE ret yok; dugum sayisi beklentisi 5

```
##[error]Process completed with exit code 1.
```

### ❌ Build APK · failure · 2026-11-30 11:49 · `compile-check/f3-timeline`

Build APK

```
SwarmPlannerTest > isci_sayisi_gorevden_bagimsiz_verilebilir FAILED
java.lang.AssertionError at SwarmPlannerTest.kt:76
SwarmPlannerTest > bos_gorev_suru_acmaz FAILED
java.lang.AssertionError at SwarmPlannerTest.kt:23
> Task :app:testGithubDebugUnitTest FAILED
* Exception is:
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:testGithubDebugUnitTest'.
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
Caused by: org.gradle.api.internal.exceptions.MarkedVerificationException: There were failing tests. See the report at: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/build/reports/tests/testGithubDebugUnitTest/index.html
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
BUILD FAILED in 3m 12s
##[error]Process completed with exit code 1.
```

### ❌ Ozel Guard · failure · 2026-11-30 11:49 · `compile-check/f3-timeline`

fix(F7): perLeader += mutableListOf() tip cikarimini bozuyordu

```
##[error]Process completed with exit code 1.
```

### ❌ Build APK · failure · 2026-11-30 11:44 · `compile-check/f3-timeline`

Build APK

```
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/main/java/com/openminis/app/agent/team/SwarmPlanner.kt:104:31 'val' cannot be reassigned.
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/main/java/com/openminis/app/agent/team/SwarmPlanner.kt:104:31 Assignment type mismatch: actual type is 'kotlin.collections.List<kotlin.collections.MutableList<kotlin.String>>', but 'kotlin.collections.MutableList<kotlin.collections.MutableList<kotlin.String>>' was expected.
> Task :app:compileGithubDebugKotlin FAILED
* Exception is:
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileGithubDebugKotlin'.
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
at org.jetbrains.kotlin.gradle.tasks.TasksUtilsKt.throwExceptionIfCompilationFailed(tasksUtils.kt:21)
BUILD FAILED in 1m 42s
· ^e: file://
```

### ❌ Ozel Guard · failure · 2026-11-30 11:43 · `compile-check/f3-timeline`

feat(F7): suru planlayicisi - kucuk agac, saf ve testli

```
##[error]Process completed with exit code 1.
```

### ❌ Ozel Guard · failure · 2026-11-30 11:11 · `compile-check/f3-timeline`

fix(F6 test): iki vaka yanlisti

```
##[error]Process completed with exit code 1.
```


## 2026-12-07 15:29 — son 30 koşu
### ❌ Ozel Guard · failure · 2026-12-07 11:42 · `entegrasyon/urun-v2`

plan(tur3): 16 is, 4 paket (5-5-4-2) + IKI YENI KURAL

```
##[error]Process completed with exit code 1.
```

### ❌ Ozel Guard · failure · 2026-12-07 06:47 · `entegrasyon/urun-v2`

docs(durum): .161 — 22 gorev kapandi, defter 0 acik, tur kapandi

```
##[error]Process completed with exit code 1.
```

### ❌ Slice Gate · failure · 2026-12-07 06:26 · `entegrasyon/urun-v2`

fix(test): J.Kind -> tam ad (object uzerinden nested enum)

```
^[[36;1m# and then dies with NoClassDefFoundError: kotlin/jvm/internal/Intrinsics^[[0m
##[error]Process completed with exit code 1.
```

### ❌ Ozel Guard · failure · 2026-12-07 06:26 · `entegrasyon/urun-v2`

fix(test): J.Kind -> tam ad (object uzerinden nested enum)

```
##[error]Process completed with exit code 1.
```

### ❌ Build APK · failure · 2026-12-07 06:07 · `ozel/160-fix`

Build APK

```
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/test/java/com/openminis/app/agent/Package4Test.kt:68:25 Unresolved reference 'Kind'.
> Task :app:compileGithubDebugUnitTestKotlin FAILED
* Exception is:
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileGithubDebugUnitTestKotlin'.
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
at org.jetbrains.kotlin.gradle.tasks.TasksUtilsKt.throwExceptionIfCompilationFailed(tasksUtils.kt:21)
BUILD FAILED in 2m 23s
· ^e: file://
##[error]Process completed with exit code 1.
```

### ❌ Slice Gate · failure · 2026-12-07 06:07 · `entegrasyon/urun-v2`

fix(test): joinToString lambda parametresi (i) + object uzerinden nes…

```
^[[36;1m# and then dies with NoClassDefFoundError: kotlin/jvm/internal/Intrinsics^[[0m
##[error]Process completed with exit code 1.
```

### ❌ Ozel Guard · failure · 2026-12-07 06:07 · `entegrasyon/urun-v2`

fix(test): joinToString lambda parametresi (i) + object uzerinden nes…

```
##[error]Process completed with exit code 1.
```

### ❌ Build APK · failure · 2026-12-07 05:50 · `ozel/159-p5`

Build APK

```
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/test/java/com/openminis/app/agent/Package4Test.kt:67:15 Unresolved reference 'Entry'.
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/test/java/com/openminis/app/agent/Package4Test.kt:67:29 Unresolved reference 'Kind'.
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/test/java/com/openminis/app/ui/settings/DurumAndBrandTest.kt:62:53 Unresolved reference 'i'.
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/test/java/com/openminis/app/ui/settings/DurumAndBrandTest.kt:72:53 Unresolved reference 'i'.
> Task :app:compileGithubDebugUnitTestKotlin FAILED
* Exception is:
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileGithubDebugUnitTestKotlin'.
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
Caused by: org.gradle.workers.internal.DefaultWorkerExecutor$WorkExecutionException: A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
at org.gradle.api.internal.tasks.execution.CatchExceptionTaskExecuter.execute(CatchExceptionTaskExecuter.java:36)
Caused by: org.jetbrains.kotlin.gradle.tasks.CompilationErrorException: Compilation error. See log for more details
at org.jetbrains.kotlin.gradle.tasks.TasksUtilsKt.throwExceptionIfCompilationFailed(tasksUtils.kt:21)
```


## 2026-12-14 20:58 — son 30 koşu
### ❌ Ozel Guard · failure · 2026-12-14 20:19 · `feat/team20-katalog`

fix(ekip): orkestrator yedek zinciri + Modifier uzanti kapisi

```
##[error]Process completed with exit code 1.
```

### ❌ Docs live · failure · 2026-12-14 20:19 · `feat/team20-katalog`

fix(ekip): orkestrator yedek zinciri + Modifier uzanti kapisi

```
^[[36;1m  echo "::error::üretim deterministik değil — ikinci geçişte dosya değişti"^[[0m
##[error]üretim deterministik değil — ikinci geçişte dosya değişti
##[error]Process completed with exit code 1.
```

### ❌ Build APK · failure · 2026-12-14 19:49 · `feat/team20-katalog`

Build APK

```
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/main/java/com/openminis/app/ui/team/RunningTeamsScreen.kt:122:37 Unresolved reference 'fillMaxWidth'.
> Task :app:compileGithubDebugKotlin FAILED
BUILD FAILED in 3m 33s
##[error]Process completed with exit code 1.
^[[36;1m  echo "::error::lint raporu üretilmedi ($R)"^[[0m
^[[36;1m  echo "::error::${ERRS} lint hatası — yukarıdaki satırlar"^[[0m
##[error]lint raporu üretilmedi (src/android/app/build/reports/lint-results-githubDebug.xml)
##[error]Process completed with exit code 1.
e: file:///home/runner/work/openminis-custom/openminis-custom/src/android/app/src/main/java/com/openminis/app/ui/team/RunningTeamsScreen.kt:122:37 Unresolved reference 'fillMaxWidth'.
> Task :app:compileGithubDebugKotlin FAILED
* Exception is:
org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':app:compileGithubDebugKotlin'.
```

### ❌ Ozel Guard · failure · 2026-12-14 19:49 · `feat/team20-katalog`

feat(ayar): eszamanlilik kaydiricisi + kalici ayar (v224)

```
##[error]Process completed with exit code 1.
```

### ❌ Docs live · failure · 2026-12-14 19:49 · `feat/team20-katalog`

feat(ayar): eszamanlilik kaydiricisi + kalici ayar (v224)

```
^[[36;1m  echo "::error::üretim deterministik değil — ikinci geçişte dosya değişti"^[[0m
##[error]üretim deterministik değil — ikinci geçişte dosya değişti
##[error]Process completed with exit code 1.
```

