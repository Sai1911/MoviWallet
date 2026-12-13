import {defineConfig} from '@playwright/test';
export default defineConfig({
 testDir:'tests/admin',workers:1,timeout:45000,
 use:{channel:'chrome',baseURL:'http://localhost:3000',headless:true,viewport:{width:1280,height:900}},
 reporter:'list',outputDir:'.presentation-build/admin-test-results'
});
