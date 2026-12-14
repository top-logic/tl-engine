/// <reference types="vitest/config" />
import { readdirSync, rmSync } from 'node:fs'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'

const OUT_DIR = '../src/main/webapp/script'

/** The chunk both entries import: its name carries its content hash, see `chunkFileNames`. */
const SHARED_CHUNK = /^tl-chat-shared(-[\w-]+)?\.js$/

/**
 * Deletes the shared chunks of earlier builds. The output folder is not emptied (it holds a file of
 * the repository), and every build writes its chunk under a new name.
 */
function dropEarlierChunks(): Plugin {
  return {
    name: 'drop-earlier-chunks',
    apply: 'build',
    buildStart() {
      const dir = new URL(OUT_DIR, import.meta.url)
      for (const name of readdirSync(dir)) {
        if (SHARED_CHUNK.test(name)) rmSync(new URL(name, dir.href + '/'))
      }
    },
  }
}

export default defineConfig({
  plugins: [react({ jsxRuntime: 'classic' }), dropEarlierChunks()],
  resolve: { dedupe: ['react', 'react-dom'] },
  test: {
    // The host supplies `tl-react-bridge` in the browser and the build keeps it external, so a test
    // run has nothing to resolve it to. See `test/tl-react-bridge.ts` for what the stub covers.
    alias: { 'tl-react-bridge': new URL('./test/tl-react-bridge.ts', import.meta.url).pathname },
    // The menus of the bridge come from its source (see `test/tl-react-bridge.ts`), whose imports of React and of
    // floating-ui would otherwise resolve to the copies in the bridge's module: one React only, the one of this
    // module, or the hooks of the bridge's components fail.
    server: { deps: { inline: [/@floating-ui/] } },
    // A JUnit report next to the surefire reports of the module, so CI collects the JS test results
    // together with the Java ones.
    reporters: ['default', 'junit'],
    outputFile: { junit: '../target/surefire-reports/TEST-vitest.xml' },
  },
  define: {
    'process.env.NODE_ENV': JSON.stringify('production'),
  },
  build: {
    sourcemap: false,
    emptyOutDir: false,
    cssCodeSplit: false,
    lib: {
      entry: {
        'tl-chat-ui': 'src/main.tsx',
        'tl-chat-seams': 'src/index.ts',
      },
      formats: ['es'],
      fileName: (_format, entryName) => `${entryName}.js`,
    },
    outDir: OUT_DIR,
    rollupOptions: {
      external: ['tl-react-bridge'],
      output: {
        // The page loads an entry under a URL with its content version, but the entry imports the
        // chunk by its file name. A fixed name would keep a browser on its cached copy of an older
        // chunk: the server answers its revalidation with "not modified", because every file of a
        // jar has the same date.
        chunkFileNames: 'tl-chat-shared-[hash].js',
        assetFileNames: (asset) => {
          const names = [...(asset.names ?? []), asset.name ?? '']
          return names.some((name) => name.endsWith('.css')) ? 'tl-chat-ui.css' : 'assets/[name][extname]'
        },
      },
    },
  },
})
