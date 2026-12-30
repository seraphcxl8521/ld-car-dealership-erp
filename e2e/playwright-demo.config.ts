import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: '.',
  testMatch: ['scripted-demo.spec.ts'],
  timeout: 180_000,
  workers: 1,
  fullyParallel: false,
  maxFailures: 1,
  webServer: [
    {
      command: 'make --no-print-directory demo-infra-reset && node scripts/build-knowledge-bundle.mjs && cd backend && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/bin/mvn -q -DskipTests -pl erp-bootstrap -am package && JAVA_HOME=/opt/homebrew/opt/openjdk@21 /opt/homebrew/opt/openjdk@21/bin/java -jar erp-bootstrap/target/erp-bootstrap-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo',
      cwd: '..',
      url: 'http://127.0.0.1:8080/actuator/health',
      reuseExistingServer: false,
      timeout: 120_000,
    },
    {
      command: 'VITE_DEMO_MODE=true pnpm dev',
      cwd: '../frontend-admin',
      url: 'http://127.0.0.1:5173',
      reuseExistingServer: false,
      timeout: 60_000,
    },
  ],
  use: {
    baseURL: 'http://127.0.0.1:5173',
    channel: 'chrome',
    headless: true,
    screenshot: 'only-on-failure',
    reducedMotion: 'reduce',
  },
})
