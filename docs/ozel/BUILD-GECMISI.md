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

