import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { svelte } from "@sveltejs/vite-plugin-svelte";
import { defineConfig } from "vite";

const frontendRoot = dirname(fileURLToPath(import.meta.url));
export default defineConfig({
  root: frontendRoot,
  base: "/",
  plugins: [svelte()],
  server: {
    fs: {
      allow: [resolve(frontendRoot, "..")]
    }
  },
  build: {
    emptyOutDir: false,
    outDir: resolve(frontendRoot, "../build/generated/resources/frontend/eu/hexasis/baseline/admin"),
    lib: {
      entry: resolve(frontendRoot, "src/main.ts"),
      formats: ["es"],
      fileName: "admin-app"
    },
    rollupOptions: {
      output: {
        inlineDynamicImports: true,
        entryFileNames: "js/admin-app.js",
        assetFileNames: "assets/[name][extname]"
      }
    }
  }
});