import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { defineConfig, loadEnv } from 'vite'


export default defineConfig( ({mode}) => {
    const env = loadEnv(mode, process.cwd(),'')

    return {
        plugins: [react(), tailwindcss()],
            server: {
              proxy: {
                [env.VITE_API_BASE_URL]: {
                  target: env.API_PROXY_TARGET,
                  changeOrigin: true,
                },
              },
            },
        }

})

