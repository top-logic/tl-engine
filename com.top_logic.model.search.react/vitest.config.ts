import { defineConfig } from 'vitest/config';
import { lezer } from '@lezer/generator/rollup';
import path from 'path';

/** The module of tl-react-bridge, whose React the code editor renders with. */
const BRIDGE_MODULE = path.resolve(__dirname, '../com.top_logic.layout.react');

/** The module of tl-code-editor, which owns the CodeMirror and Lezer runtime of the language. */
const CODE_EDITOR_MODULE = path.resolve(__dirname, '../com.top_logic.layout.react.codeedit');

/** The module of the server-side parser, whose specification the grammar of the editor is tested with. */
const PARSER_MODULE = path.resolve(__dirname, '../com.top_logic.model.search');

// The test setup is a configuration of its own, so that the bundle build (vite.config.ts) stays
// untouched by it. In the bundle, tl-react-bridge and tl-code-editor are external; here, both are
// part of the test, and the generated parser gets the Lezer runtime of the code editor through the
// same shim as in the bundle.
export default defineConfig({
  plugins: [lezer()],
  resolve: {
    alias: [
      { find: 'tl-react-bridge', replacement: path.resolve(BRIDGE_MODULE, 'react-src/bridge-entry.ts') },
      { find: 'tl-code-editor', replacement: path.resolve(CODE_EDITOR_MODULE, 'react-src/code-editor-entry.ts') },
      { find: /^(react|react-dom)(\/.*)?$/, replacement: path.resolve(BRIDGE_MODULE, 'node_modules') + '/$1$2' },
    ],
  },
  // The folders a test may read files from.
  server: { fs: { allow: [__dirname, PARSER_MODULE] } },
  test: {
    include: ['react-src/**/*.test.{ts,tsx}'],
    // The bridge installs DOM observers when it is loaded.
    environment: 'jsdom',
    // A JUnit report next to the surefire reports of the module, so CI collects the JS test results
    // together with the Java ones.
    reporters: ['default', 'junit'],
    outputFile: { junit: 'target/surefire-reports/TEST-vitest.xml' },
  },
});
