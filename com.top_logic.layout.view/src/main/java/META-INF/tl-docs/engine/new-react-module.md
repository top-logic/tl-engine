---
description: Read when creating a module of its own for React controls - package.json, tsconfig.json, vite.config.ts with tl-react-bridge shims, the entry file, frontend-maven-plugin in the pom.xml, changing an NPM dependency (npm ci, package-lock.json, tl.npm.install, .npmrc with min-release-age, allowScripts, urgent security update), ClientResources registration, a control taking files dropped from the desktop (FileDropSurface, useFileDrop), building and common errors.
order: 15
---

# New React Control Module

## When to use

When you need React controls in a separate module (not in `com.top_logic.layout.react` itself). Typical reasons:
- Third-party npm library integration (Chart.js, CodeMirror, etc.)
- Domain-specific controls that don't belong in the core React module

## Required files

All files from the [general module checklist](doc:engine/new-module-checklist) plus the following.

### 1. `package.json`

```json
{
  "name": "tl-my-module",
  "version": "0.0.0",
  "private": true,
  "scripts": {
    "build": "vite build"
  },
  "devDependencies": {
    "@types/react": "^19.0.0",
    "@vitejs/plugin-react": "^4.3.0",
    "typescript": "^5.7.0",
    "vite": "^6.0.0"
  },
  "allowScripts": {
    "esbuild": true,
    "fsevents": false
  }
}
```

Add third-party React libraries (e.g. `react-chartjs-2`) under `dependencies`, **not** `devDependencies`.

Do **not** add `react` or `react-dom` as dependencies — they come from `tl-react-bridge`.

`allowScripts` names the packages whose install scripts may run (`true`) or are skipped (`false`), see
[Install scripts](#install-scripts).

Next to the `package.json` belongs an `.npmrc`. npm reads only the one in the directory of the
`package.json`, so every such directory needs its own:

```
# Days a version must have been public before npm chooses it.
min-release-age=7

# Fail on an install script that "allowScripts" in package.json neither allows nor denies.
strict-allow-scripts=true
```

The `package-lock.json` is created by the first build and committed, see
[Changing an NPM dependency](#changing-an-npm-dependency).

### 2. `tsconfig.json`

```json
{
  "compilerOptions": {
    "target": "ES2020",
    "module": "ESNext",
    "lib": ["ES2020", "DOM", "DOM.Iterable"],
    "jsx": "react-jsx",
    "strict": true,
    "esModuleInterop": true,
    "skipLibCheck": true,
    "forceConsistentCasingInFileNames": true,
    "moduleResolution": "bundler",
    "resolveJsonModule": true,
    "isolatedModules": true,
    "outDir": "dist",
    "paths": {
      "tl-react-bridge": ["../com.top_logic.layout.react/react-src/bridge-entry.ts"]
    }
  },
  "include": ["react-src"]
}
```

The `paths` mapping enables TypeScript to resolve `tl-react-bridge` types during development.

### 3. `vite.config.ts`

#### Simple case (no third-party React libraries)

If your controls only import from `tl-react-bridge` (like `tl-demo`):

```typescript
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react({ jsxRuntime: 'classic' })],
  define: {
    'process.env.NODE_ENV': JSON.stringify('production'),
  },
  build: {
    lib: {
      entry: 'react-src/my-module-entry.ts',
      fileName: () => 'tl-my-module.js',
      formats: ['es'],
    },
    outDir: 'src/main/webapp/script',
    emptyOutDir: false,
    rollupOptions: {
      external: ['tl-react-bridge'],
    },
  },
});
```

#### With third-party React libraries

If your module uses npm packages that `import from 'react'` internally (e.g. `react-chartjs-2`, `react-select`), you **must** add `resolve.alias` to redirect these imports to `tl-react-bridge`. Without this, the library bundles its own React copy, causing **"useState is null"** errors at runtime.

```typescript
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import path from 'path';

export default defineConfig({
  plugins: [react({ jsxRuntime: 'classic' })],
  define: {
    'process.env.NODE_ENV': JSON.stringify('production'),
  },
  resolve: {
    alias: {
      // Order matters: more specific paths first.
      'react/jsx-runtime': path.resolve(__dirname, 'react-src/react-jsx-runtime-shim.ts'),
      'react-dom': path.resolve(__dirname, 'react-src/react-dom-shim.ts'),
      'react': path.resolve(__dirname, 'react-src/react-shim.ts'),
    },
  },
  build: {
    lib: {
      entry: 'react-src/my-module-entry.ts',
      fileName: () => 'tl-my-module.js',
      formats: ['es'],
    },
    outDir: 'src/main/webapp/script',
    emptyOutDir: false,
    rollupOptions: {
      external: ['tl-react-bridge'],
    },
  },
});
```

The three shim files:

**`react-src/react-shim.ts`**

Libraries import React as a namespace (`import * as React from 'react'`) and read its API from it,
some of it under a computed name (emotion looks up `useInsertionEffect` that way). Name the
complete public API of React, not only the hooks the library is seen to use (see
`com.top_logic.layout.react.mui/react-src/react-shim.ts`):

```typescript
import { React } from 'tl-react-bridge';
export default React;
export const {
  Activity, Children, Component, Fragment, Profiler, PureComponent, StrictMode, Suspense,
  addTransitionType, cache, cacheSignal, cloneElement, createContext, createElement, createRef,
  forwardRef, isValidElement, lazy, memo, startTransition, use, useActionState, useCallback,
  useContext, useDebugValue, useDeferredValue, useEffect, useEffectEvent, useId,
  useImperativeHandle, useInsertionEffect, useLayoutEffect, useMemo, useOptimistic, useReducer,
  useRef, useState, useSyncExternalStore, useTransition, version,
} = React as typeof React & Record<string, any>;
```

**`react-src/react-dom-shim.ts`**
```typescript
import { ReactDOM } from 'tl-react-bridge';
export default ReactDOM;
export const {
  createPortal, flushSync, preconnect, prefetchDNS, preinit, preinitModule, preload,
  preloadModule, requestFormReset, unstable_batchedUpdates, useFormState, useFormStatus, version,
} = ReactDOM as typeof ReactDOM & Record<string, any>;
```

**`react-src/react-jsx-runtime-shim.ts`**

The bridge re-exports the automatic JSX runtime of its React instance; the shim passes it on:

```typescript
export { jsx, jsxs, Fragment } from 'tl-react-bridge';
```

Never substitute `React.createElement` for `jsx`: prebuilt library code calls
`jsx(type, props, key)` with the children inside `props`, and `createElement` reads the third
argument as children — every keyed element (and every call passing an explicit `undefined` key)
would lose its children.

### 4. Entry file

Name it after the bundle, as the existing modules do (`chartjs-entry.ts`, `code-editor-entry.ts`,
`wysiwyg-entry.ts`); the plain name `controls-entry.ts` belongs to the framework module
`com.top_logic.layout.react` itself.

```typescript
// react-src/my-module-entry.ts
//
// IMPORTANT: All components MUST import React from 'tl-react-bridge' (not 'react').

import { register } from 'tl-react-bridge';
import MyControl from './controls/MyControl';

register('MyControl', MyControl);
```

### 5. `pom.xml` — frontend-maven-plugin

Add to `<build><plugins>`:

```xml
<plugin>
  <groupId>com.github.eirslett</groupId>
  <artifactId>frontend-maven-plugin</artifactId>
  <executions>
    <execution>
      <id>install-node</id>
      <goals><goal>install-node-and-npm</goal></goals>
    </execution>
    <execution>
      <id>npm-install</id>
      <goals><goal>npm</goal></goals>
      <configuration><arguments>${tl.npm.install}</arguments></configuration>
    </execution>
    <execution>
      <id>npm-build</id>
      <phase>generate-resources</phase>
      <goals><goal>npm</goal></goals>
      <configuration><arguments>run build</arguments></configuration>
    </execution>
  </executions>
</plugin>
```

The version of the plugin, the Node version and the property `tl.npm.install` (value `ci`) come from the
TopLogic parent POMs (`tl-parent-all`). A project without such a parent sets them itself. It needs a Node
version that brings npm 11.17 or later: an older npm ignores settings of the `.npmrc`.

### 6. `metaConf.txt` + client resource registration

**`src/main/webapp/WEB-INF/conf/metaConf.txt`:**
```
tl-my-module.conf.config.xml
```

**`src/main/webapp/WEB-INF/conf/tl-my-module.conf.config.xml`:** the bundle (and any stylesheet of
its own) is announced through the `ClientResources` service, the way every React module in this
repository does it. `requires` orders the bundle after the bridge that owns the React instance.

```xml
<?xml version="1.0" encoding="utf-8" ?>
<application xmlns:config="http://www.top-logic.com/ns/config/6.0">
  <services>
    <config service-class="com.top_logic.layout.react.resource.ClientResources">
      <instance class="com.top_logic.layout.react.resource.ClientResources">
        <resources>
          <module-script name="tl-my-module"
            requires="tl-react-bridge"
            resource="/script/tl-my-module.js"
            specifier="tl-my-module"
          />
          <stylesheet name="tl-my-module-css"
            layer="tl"
            resource="/style/tlMyModule.css"
          />
        </resources>
      </instance>
    </config>
  </services>
</application>
```

A stylesheet of an engine module names the cascade layer `tl` of the engine's styles (`layer="tl"`),
so that a component library (layer `mui`) and the stylesheets of an application (unlayered) override
it, whatever the specificity of their rules — see
[Cascade layers](doc:view-layer/theme-tokens#cascade-layers). The page imports it into that layer
with a `<style>@import url("…") layer(tl);</style>` instead of a `<link>`. Without `layer` stay an
application's own stylesheet and a stylesheet that overrides unlayered styles a library writes into
the page at runtime (e.g. `tlCodeEditor.css` against the base theme of CodeMirror).

### 7. Control component pattern

```typescript
import { React, useTLCommand } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';

const MyControl: React.FC<TLCellProps> = ({ controlId, state }) => {
  const sendCommand = useTLCommand();
  // Use React.useState, React.useRef, etc. (from tl-react-bridge)
  return <div id={controlId}>...</div>;
};

export default MyControl;
```

A control that displays objects to choose from says where the keyboard enters it, with
`{...keyboardEntryProps()}` of `tl-react-bridge` on its grid, list box or preferred entry. When the user
comes back to it from the detail that replaced it (`<adaptive-detail>` on a phone, `<tile-stack>`), or the
tab, sidebar item or rail section having the focus disappears and leaves this content, the focus goes to the marked element, or to the first tab stop within it if it takes no focus itself.

### 8. Java UIElement + ReactControl

Step by step in [A new `UIElement` with a client component of its own](doc:view-layer/new-ui-element). For a full pattern see `ChartElement.java`
and `ReactChartJsControl.java` in `com.top_logic.layout.react.chartjs`.

### Files dropped on a control

A control taking [files from the desktop](doc:view-layer/file-drop) implements `UploadHandler` and leaves the drop to a `FileDropSurface`:

```java
@ReactCommandHandler(value = DropSupport.CMD_FILE_DROP_PROBE, technical = true)
void handleFileDropProbe(FileDropProbeArguments args) {
	_fileDrops.probe(args);
}

@Override
public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
	_fileDrops.upload(parts);
	return null;
}
```

- The constructor creates it with `new FileDropSurface(this, context, this::putState)`; a control with items of its own additionally passes a `DropPlace.Resolver`, which finds the object behind the key of an item.
- `setDeclared(…)` gives it the declared drops (`DeclaredDrop.bind(…)` for a list of `<file-drop>`s), `setCommands(…)` the commands among which it finds the uploads with `drop="true"`; `refresh()` is called when either changes.
- `onCleanup()` calls `cleanup()`, `uploadArgumentsType()` returns `DropUploadArguments.class`, and `scriptingCommandState(…)` answers `uploadState()` for the command `UploadArguments.COMMAND_NAME`.

The client connects the hook `useFileDrop` to the outermost element. `WHOLE_CONTROL` is the place of a control without items; one with items passes a function returning the key and the zone under the pointer, and marks the item with `fileDrop.itemState(key)`:

```typescript
import { useFileDrop, WHOLE_CONTROL } from 'tl-react-bridge';

const fileDrop = useFileDrop(WHOLE_CONTROL);
return (
  <div id={controlId}
    data-tl-state={fileDrop.rootState}
    aria-busy={fileDrop.busy || undefined}
    onDragOver={fileDrop.onDragOver}
    onDragLeave={fileDrop.onDragLeave}
    onDrop={fileDrop.onDrop}>
    ...
    {fileDrop.overlay}
  </div>
);
```

`ToolbarControl` with `TLPanel.tsx` is the pattern for a control as a whole, `DataListControl` with `TLDataList.tsx` for one with items.

## Build

Always from project root:
```bash
mvn install -DskipTests=true -pl my.new.module
```

Never `cd` into the module. Never run `npx vite build` directly.

The bundle the build writes to `src/main/webapp/script/` is a build product and is listed in the
module's `.gitignore`, so it is absent from a fresh checkout and stale after a branch switch until the
module is built again: run `mvn compile` on the React modules, or let Eclipse do it — the
`frontend-maven-plugin` ships an m2e lifecycle mapping that runs the `npm` build on a project build.

**After changing `react-src/*.ts(x)` in `com.top_logic.layout.react`, rebuild the *app* module too** (e.g. `mvn install -pl com.top_logic.demo.react`), not just `layout.react`. The running app serves `script/tl-react-bridge.js` from the app's exploded overlay (`target/<app>-app/script/`), which stays a stale copy until the app module is rebuilt — Java jars, by contrast, resolve fresh from the local m2 repo on restart. Symptom: server-side changes take effect but client-side changes silently don't. Verify with `grep -rl "<new string>" com.top_logic.demo.react/target`.

## Changing an NPM dependency

The build installs the packages with `npm ci`: exactly the versions and checksums of the
`package-lock.json`, locally as well as on the build server. It never changes that file and fails if it
does not match the `package.json`. To add, update or remove a dependency, or to create the first
`package-lock.json` of a new module:

1. Edit the `package.json`.
2. Build the module once with `npm install`, which updates the `package-lock.json`:
   ```bash
   mvn install -Dtl.npm.install=install -pl my.new.module
   ```
3. Commit `package.json` and `package-lock.json` together.

### Waiting time

Malicious versions of known packages are often discovered and withdrawn soon after their publication.
`min-release-age=7` makes npm choose only versions that have been public for at least seven days, also for
the packages a dependency requires. If the `package.json` asks for a younger version, `npm install` fails
with `ETARGET` (`No matching version found for … with a date before …`). `npm ci` does not check the age:
what the `package-lock.json` contains can always be built.

Renovate applies the same waiting time to its updates of Maven and NPM packages (`renovate.json`).

### Urgent security update

Renovate proposes the fix of a known vulnerability without waiting. If the fixed version of an NPM package
is younger than seven days, npm still refuses it, and the pull request of Renovate reports the `ETARGET`
error instead of an updated `package-lock.json`. If the update cannot wait, continue on the branch of that
pull request, or on one of your own:

1. Read what changed in the version. The exception gives up the protection of the waiting time.
2. Name the fixed version exactly in the `package.json`, without `^`: npm exempts a package, not a version,
   and would otherwise install the newest one in the range. A package that is only required by another one is
   named under `overrides`.
3. Exempt the package in the `.npmrc` next to the `package.json`:
   ```
   min-release-age-exclude[]=some-package
   ```
4. Build once with `-Dtl.npm.install=install` as above and commit `package.json`, `package-lock.json` and
   `.npmrc` together.
5. When the version is seven days old, remove the line from the `.npmrc` and restore the range in the
   `package.json`, starting at the fixed version (`^1.2.3`).

Do not remove the line earlier. Renovate regularly creates the `package-lock.json` anew (lock file
maintenance), with the settings of the `.npmrc`. Without the line that run fails, or falls back to an older
version if the range allows one.

### Install scripts

A package may bring a script that npm runs during the installation, on the machine of the developer as well
as on the build server. Only scripts of packages listed in `allowScripts` with `true` run. An unlisted
package with such a script fails the build with `ESTRICTALLOWSCRIPTS`; the message names the package and,
if known, the script. Read the script, then add the package by its name, without a version:

- `true` if the package does not work without its script, like `esbuild`, which vite requires,
- `false` to install the package without running the script, like `fsevents`, which is only installed on macOS.

List only packages the `package-lock.json` contains.

## Common errors

| Error | Cause | Fix |
|-------|-------|-----|
| `npm ci` can only install packages when your package.json and package-lock.json … are in sync | Dependency changed without updating the `package-lock.json` | [Build once with `-Dtl.npm.install=install`](#changing-an-npm-dependency) |
| `ETARGET`, `No matching version found for … with a date before …` | The version is younger than seven days | Take an older one, or see [Urgent security update](#urgent-security-update) |
| `ESTRICTALLOWSCRIPTS` | A package with an install script nobody has decided about | See [Install scripts](#install-scripts) |
| "Component not registered: X" | Bundle not announced as a client resource, or the registered name differs from the one the control mounts | Add the `ClientResources` section (step 6), compare the names |
| "useState is null" / "useRef is null" | Duplicate React instance from third-party lib | Add `resolve.alias` shims in `vite.config.ts` |
| Script not in HTML page | `metaConf.txt` missing | Create `metaConf.txt` listing the `.conf.config.xml` |
| CSS not applied | Stylesheet not announced | Add a `<stylesheet>` resource (step 6); a theme-level stylesheet needs `WEB-INF/themes/core/theme.xml` |
| Build fails with "Cannot find module 'tl-react-bridge'" | `tsconfig.json` paths missing | Add `paths` mapping to `tsconfig.json` |
