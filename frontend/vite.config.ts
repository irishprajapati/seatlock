import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

/**
 * The dev server proxies the API so the browser only ever talks to one origin
 * (http://127.0.0.1:5173). That is why the Spring Boot backend needs no CORS
 * configuration: there is no cross-origin request.
 */
export default defineConfig({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': { target: 'http://127.0.0.1:8081', changeOrigin: true },
      '/actuator': { target: 'http://127.0.0.1:8081', changeOrigin: true },
    },
  },
});
