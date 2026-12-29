import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

/** The API, and the pages for search engines that the backend writes. */
const backend = Object.fromEntries(
  ['/api', '/events', '/markets', '/types', '/stocks', '/methods', '/robots.txt', '/sitemap.xml']
    .map((path) => [path, { target: 'http://localhost:8080', changeOrigin: true }]),
);

/** Added after Vite's own pass, which would take the address for a file. Absolute when the setting is there at build time. */
const canonical = {
  name: 'canonical',
  transformIndexHtml: {
    order: 'post',
    handler: () => [{
      tag: 'link',
      attrs: { rel: 'canonical', href: `${(process.env.EVENT_ALPHA_PUBLIC_URL ?? '').replace(/\/+$/, '')}/` },
      injectTo: 'head',
    }],
  },
};

export default defineConfig({
  plugins: [react(), canonical],
  server: { port: 5173, proxy: backend },
  preview: { proxy: backend },
});