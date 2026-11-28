import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
export default defineConfig({plugins:[vue()],server:{proxy:{'/api':'http://127.0.0.1:18790','/v1':'http://127.0.0.1:18790'}}})
