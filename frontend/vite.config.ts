import { defineConfig, loadEnv } from 'vite';

export default defineConfig(({ command, isPreview, mode }) => {
  if (command !== 'serve' || isPreview) {
    return {};
  }

  const env = loadEnv(mode, process.cwd(), 'BACKEND_ORIGIN');
  if (!env.BACKEND_ORIGIN) {
    throw new Error('Set BACKEND_ORIGIN to the verified loopback HTTP origin for your demo backend.');
  }

  const target = new URL(env.BACKEND_ORIGIN);
  if (target.protocol !== 'http:' || target.hostname !== '127.0.0.1' ||
      !target.port || env.BACKEND_ORIGIN !== target.origin) {
    throw new Error('BACKEND_ORIGIN must be an HTTP origin with host 127.0.0.1 and an explicit port.');
  }

  // Spring Security uses the original Host for same-origin login and logout redirects.
  const proxy = { target: target.origin, changeOrigin: false };

  return {
    server: {
      host: '127.0.0.1',
      proxy: {
        '^/api(?:/|$)': proxy,
        '^/login(?:[?]|$)': proxy,
        '^/logout(?:[?]|$)': proxy,
      },
    },
  };
});
