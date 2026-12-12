import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { svelte } from "@sveltejs/vite-plugin-svelte";
import { defineConfig } from "vite";

const frontendRoot = dirname(fileURLToPath(import.meta.url));
const legacyAdminModuleRoot = resolve(
  frontendRoot,
  "../src/main/resources/eu/hexasis/baseline/admin/js"
).replaceAll("\\", "/");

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
    emptyOutDir: true,
    outDir: resolve(frontendRoot, "../build/generated/resources/frontend/eu/hexasis/baseline/admin"),
    lib: {
      entry: resolve(frontendRoot, "src/main.js"),
      formats: ["es"],
      fileName: "admin-app"
    },
    rollupOptions: {
      output: {
        entryFileNames: "js/admin-app.js",
        chunkFileNames: "js/[name].js",
        assetFileNames: "assets/[name][extname]",
        manualChunks(id) {
          if (id.replaceAll("\\", "/").startsWith(`${legacyAdminModuleRoot}/`)) {
            return "legacy-admin";
          }
        }
      }
    }
  }
});