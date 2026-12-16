# AGENTS.md

## Purpose

This file defines repository-wide instructions for coding agents working on this Android project.

Use it to decide:

* where a change belongs;
* which UI primitives and architectural boundaries must be preserved;
* how user-visible text must be authored;
* what to verify before reporting a task as complete.

Task-specific maintainer instructions take precedence over this file. For focused requests, make the
smallest coherent change that satisfies the request. For broad behavior changes or refactors, first
identify the nearest existing implementation pattern and preserve the project structure.

---

## Repository package layout

The application code is rooted at `org.bakasu.bakasu`.

* `data/` — data repositories and related data-layer implementation.
* `ui/` — user-interface code, including pages, state, and reusable Compose components.

Preserve these responsibilities. Do not move code into a convenient but incorrect package merely to
complete a change faster.

### Common, Mobile and Wear modules

`:common` is an Android library shared by the `:mobile` and `:wear` application modules. Both
applications keep the same application ID, neither depends on the other, and `:common` must not
depend on either application.

* `common/src/main` holds shared data, domain, ViewModels, components, resources, AIDL and native
  code, with no device flavors; `mobile/src/main` and `wear/src/main` hold each entry point, UI and
  platform registrations.
* Keep the original packages. The shared namespace is `org.bakasu.bakasu`; the application
  namespaces are `org.bakasu.bakasu.mobile` and `org.bakasu.bakasu.wear`. Use the owning module's
  `R`, and name components explicitly in the application manifests.
* Inject `ManagerDevice` through Koin for form-factor behavior. Do not add device flavors or
  application dependencies to `:common`.
* Each `KernelSUApplication` supplies platform modules to `BaseKernelSUApplication`, which starts
  Koin once and runs `InitializeApplicationUseCase`; each application provides `ui/MainActivity.kt`
  and its own `di/PlatformModules.kt`. Both keep the launcher component, alternate icon alias,
  shortcut and incoming Intent contracts. Do not restore runtime forwarding from the phone entry
  point to a class absent from the mobile APK.
* Wear-only sources stay in Wear: `data/file` (`WearFileRepository`, `WearFileProvider`),
  `data/network/WearLinkRepository`, `OpenWearExternalLinkUseCase`, `WearPreferencesViewModel`,
  `MANAGE_EXTERNAL_STORAGE` and the built-in file picker. The RFCOMM companion bridge in
  `data/companion` stays shared, and `WearBridgeSetupActivity` and `RemoteWebUIActivity` must remain
  available in mobile builds. Do not reintroduce Wear Compose, Navigation 3, Wear input or
  cnwearoverlay as shared runtime dependencies.
* Build one application with `:mobile:assembleRelease` or `:wear:assembleRelease`; run
  `:common:lintDebug :mobile:lintDebug :wear:lintDebug` to match CI. APK outputs are under
  `<module>/build/outputs/apk/<buildType>/`, mappings under
  `<module>/build/outputs/mapping/<buildType>/`, and shared JNI builds belong to `:common`.

### Data layer

Repository implementations belong under `org.bakasu.bakasu.data` and its subpackages. Keep
persistence, data loading, mapping, and repository concerns in this layer. Do not embed UI
composition or presentation-only behavior in repositories.

### Koin dependency injection

Dependency injection is configured in `org.bakasu.bakasu.di.AppModules` and started by the
application. Keep registrations in the existing module groups:

* `coreModule` contains process-wide infrastructure and qualified shared scopes;
* `repositoryModule` contains repository and data-source implementations;
* `useCaseModule` contains domain use cases and wires them to repositories;
* `viewModelModule` contains screen ViewModels, including parameterized ViewModels.

Use constructor injection for new classes. Register a new dependency in the module matching its
layer, and use `single` for shared stateless or repository objects, `factory` for short-lived
use-case objects, and `viewModel`/`viewModelOf` for ViewModels. Reuse existing qualifiers such as
`applicationScopeQualifier`; do not create a second Koin container or resolve dependencies with
manual service locators.

Compose screens obtain dependencies with `koinInject<T>()` and ViewModels with `koinViewModel<T>()`.
Parameterized ViewModels must use Koin parameters (`parametersOf`) at the screen boundary. Keep
Koin lookup out of repositories and use cases; their dependencies belong in constructors so the
domain and data layers remain directly testable.

Resolve dependencies and collect state only where they are needed. Keep feature-specific Koin
lookups in the screen, navigation entry, or active feature that uses them. In navigation hosts
such as Wear's `Manager.kt`, only resolve dependencies required by the host itself at startup.
When several destinations share a ViewModel, preserve their common owner and defer the lookup
until the feature is used. Use `koinActivityViewModel<T>()` for activity-owned ViewModels shared
across navigation entries.

### Repository and use-case boundaries

Repositories live under `org.bakasu.bakasu.data` and own persistence, platform access,
networking, caching, and data-source coordination. Use cases live under
`org.bakasu.bakasu.domain.usecase` and expose one focused domain operation by composing
repositories and other domain dependencies. ViewModels orchestrate use cases and expose UI state;
screens and reusable components render that state and send intents back to the ViewModel.

Keep the dependency direction `ui/viewmodel -> domain/usecase -> data/repository`. Do not make a
repository depend on a ViewModel or UI component, and do not move repository work into a screen.

---

## UI component conventions

For state-backed offsets in Compose, read the state inside the `Modifier.offset { ... }` lambda
so changes update placement without recomposing the surrounding UI.

### Canonical component locations

All reusable UI components must be placed under:

```text
org.bakasu.bakasu.ui.component        # shared in common/src/main, phone-only in mobile/src/main
org.bakasu.bakasu.ui.wear.component   # Wear-only in wear/src/main
```

Do not create parallel reusable-component packages inside individual pages, features, or view
models. Screen-specific composables may remain close to their screen when they are truly local, but
components intended for reuse must live in the canonical package for their scope. Phone UI must not
depend on Wear-only components and Wear UI must not depend on phone-only components; the
`WearPhoneComponentBoundary` lint check reports these violations as errors.

Wear lists use `WearList` (`ScreenScaffold` + `TransformingLazyColumn`), which applies the
round-screen transformation and leaves items unscaled on square screens, and page bodies are built
from `WearPageHeader`, `WearSectionHeader`, `WearChip` and `WearActionButton`.

### Dialog

Every custom dialog should manage by
`org.bakasu.bakasu.ui.component.Dialog#rememberCustomDialog`,
if you need confirmDialog, use `org.bakasu.bakasu.ui.component.Dialog#rememberConfirmDialog`,
if you need loadingDialog, use `org.bakasu.bakasu.ui.component.Dialog#rememberLoadingDialog`

Dialogs are drawn per form factor: the phone renders the Material dialog bodies above, the watch
renders its own wearables variants (`WearNoticeDialog`, `rememberWearConfirmDialog`) and does not
reuse the phone dialog composables. The handle API and `PackageIcon` are the approved shared pieces.

### Settings UI

Use the settings component system under:

```text
org.bakasu.bakasu.ui.component.settings        # shared and phone settings
org.bakasu.bakasu.ui.wear.component.settings   # Wear settings adapters
```

Do not hand-build settings rows, dividers, switch rows, page-navigation rows, or similar settings
primitives when an existing settings component can express the required behavior.

#### Layout groups

Use one of the standard settings layout groups:

* `SegmentedColumn` — the default for ordinary settings groups whose complete content is statically
  known at compile time and cannot change because of runtime data updates.
* `lazySegmentedColumn` — use when the group's content is driven by data that can change at runtime,
  such as an updated collection, reordered items, additions, removals, or otherwise dynamic settings
  entries.

Choose based on whether the group can change at runtime, not on personal layout preference. Do not
replace these group components with ad-hoc columns and manually drawn separators or rounded
containers.

#### Fine-grained settings widgets

For switch controls, page-navigation entries, and other individual settings rows, use the
corresponding `SettingsBaseWidget` wrapper rather than composing an imitation manually.

Examples include:

* `SettingsSwitchWidget` for settings controlled by a switch;
* `SettingsJumpPageWidget` for settings that open or navigate to another page;
* the appropriate existing `SettingsBaseWidget` wrapper for comparable settings interactions.

Reuse the closest existing wrapper and its API. Do not manually assemble a `Row`, text, click
handler, divider, shape, and trailing icon/switch just to reproduce a standard settings widget.

### Animated corner shapes

When a component needs a dynamic rounded-corner animation, use the implementation in:

```text
org.bakasu.bakasu.ui.component.settings.material3internal.AnimatedShape.kt
```

Do not introduce duplicate animated-shape implementations or manually interpolate equivalent corner
geometry when `AnimatedShape.kt` fits the need.

---

## Text and Android resources

### No hardcoded user-visible text

All user-visible text is forbidden from being hardcoded in Kotlin, Java, or Compose source. Use
Android string resources for labels, titles, descriptions, button text, accessibility text, errors,
and other displayed copy.

When changing user-visible wording:

* add or update the appropriate Android resource;
* preserve existing formatting placeholders and plural behavior;
* update the English default resources in `values/` and the Simplified Chinese resources in
  `values-zh-rCN/` for every user-visible string change;
* other locales may be updated independently and are not a requirement for completing a change;
* avoid embedding translated text in code, previews, or component defaults.

### Compose resource access

When a string is resolved from a Compose context, obtain it with `stringResource`, for example:

```kotlin
val title = stringResource(R.string.example_title)
```

Prefer `stringResource` whenever the value is needed in Compose. Use context-based resource access
only where Compose resource access is not available or not appropriate, such as non-Compose
data/platform code.

Do not pass hardcoded text into reusable UI components when a resource-backed value can be passed
instead.

---

## Architecture discipline

* Keep repositories and data access in `data/`.
* Keep presentation and Compose work in `ui/`.
* Put shared and phone reusable composables in `ui.component` and Wear-only ones in
  `ui.wear.component`, and prefer the settings component system for settings surfaces.
* Extend the nearest existing pattern before creating a new abstraction.
* Avoid duplicating existing widgets, shapes, or resource-access patterns.
* Use `org.bakasu.bakasu.ui.component.HorizontalPagerWithInteraction` for every phone pager and
  `org.bakasu.bakasu.ui.wear.component.WearHorizontalPager` for every Wear pager. Do not call
  `HorizontalPager` directly from screens; pager gesture arbitration belongs in these components.

---

## Coding rules

* Declare every fixed value associated with an enum entry as a member property of the enum.
  This includes resource IDs, icons, colors, flags, and other constants. Assign values in the
  enum constructor and use defaults for shared values. Never recreate these mappings with
  a separate `when`, `if` chain, lookup table, or extension function.
  Annotate translation keys with `@StringRes`, use named properties for variants such as short
  and full messages, and resolve them with `stringResource` in Compose.
* Always use `Build.VERSION_CODES` constants for Android SDK version checks. For example, write
  `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S`. Never hardcode an API level such as `31`.
* After writing code, review the changes for small helper methods and functions with only one
  call site. Inline each one at its call site and remove the unused declaration.
* Avoid declaring numeric constants at global scope. When reviewing changes, inline any field or
  constant used only once at its point of use and remove the declaration. Keep references to
  platform constants such as `Build.VERSION_CODES.S` intact.
* If a file contains only one function, method, field, property, or data class, move that
  declaration into a related file in the same layer and delete the empty file. A class with
  implementation code may have its own file even if it has only one member.
* Fix the underlying cause of lint findings. Never suppress or bypass a lint check without the
  user's explicit prior approval. This includes using `@SuppressLint`, `@Suppress`, `tools:ignore`,
  or suppression comments, adding findings to a baseline, disabling rules, or lowering severity.
* Do not add any new tests without the user's explicit prior approval.
* Do not create a Kotlin `object` solely to group helper functions. If an `object` contains only
  helpers, move them to the top level, update their call sites, and delete the `object`.
* When a Kotlin coroutines API offers both `Duration` and legacy `Long` overloads, use the
  `Duration` overload. For example, write `delay(500.milliseconds)` instead of `delay(500L)`.
* Use direct references for classes accessible at compile time or owned by this project. Do not
  use reflection or hardcoded class names to access them. For example, create the intent with
  `Intent(this, BridgeRequestActivity::class.java)` instead of passing its name to `setClassName`.
  If `:common` cannot access a class in `:mobile` or `:wear`, move the code that uses the class
  into the owning application module. If shared code needs to invoke that behavior, define an
  interface in `:common` and inject the platform implementation through Koin.
* If a class has a `companion object`, place it on the first line inside the class body.
* Limit code to three levels of indentation. If nesting goes deeper, refactor the code to
  flatten the control flow, for example by using guard clauses or early returns.

---

## Recommended workflow

For every implementation change under `manager/`, coding agents must run `./gradlew spotlessCheck`
and ensure it passes before reporting completion, just as applicable lint checks must pass. When
formatting violations are found, run `./gradlew spotlessApply`, review the formatting changes, and
rerun `./gradlew spotlessCheck`.
When changing `.editorconfig` or formatter rules, use `--no-daemon --no-configuration-cache` so
ktlint reloads the configuration instead of reusing cached rules.

For implementation tasks:

1. Identify the affected layer and the nearest comparable implementation.
2. Place new code in the canonical package for that responsibility.
3. For settings UI, select `SegmentedColumn` or `lazySegmentedColumn` based on runtime mutability,
   then use the appropriate `SettingsBaseWidget` wrapper.
4. Add or update Android resources before wiring user-visible text into UI.
5. Use `stringResource` for strings resolved in Compose.
6. Verify formatting by running `./gradlew spotlessCheck` from the manager project root.
7. Verify changes by running `./gradlew assembleRelease` from the manager project root.
8. Report exactly what was changed and whether `./gradlew spotlessCheck`,
   `./gradlew assembleRelease`, and applicable lint checks completed successfully.

---

## Completion checklist

Before completing a UI or settings task, verify:

* Reusable components are under `org.bakasu.bakasu.ui.component`, with Wear-only ones under
  `org.bakasu.bakasu.ui.wear.component`. If a component comes from a library, you MUST keep the
  original copyright notice.
* Settings screens use `org.bakasu.bakasu.ui.component.settings` components, or the Wear adapters in
  `org.bakasu.bakasu.ui.wear.component.settings` on a watch.
* Static settings groups use `SegmentedColumn`; runtime-changing groups use `lazySegmentedColumn`.
* Standard settings rows use the relevant `SettingsBaseWidget` wrapper instead of a hand-built
  equivalent.
* Dynamic corner-shape animation uses `AnimatedShape.kt` when applicable.
* Every pager is rendered through `HorizontalPagerWithInteraction` on phones and
  `WearHorizontalPager` on Wear.
* No user-visible string is hardcoded.
* Compose strings use `stringResource` whenever possible.
* Verify formatting with `./gradlew spotlessCheck` and ensure it passes before reporting completion.
* Verify the project with `./gradlew assembleRelease` before reporting completion.
* Any build or test result is reported honestly; never claim verification passed when it was not
  run.
* Ensure any lint rule checks passed.
