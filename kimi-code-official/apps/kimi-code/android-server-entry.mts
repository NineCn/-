import './preload-android';
import { startServer } from '@moonshot-ai/kap-server';

const port = Number(process.env.KIMI_PORT || '58627');
const homeDir = process.env.KIMI_CODE_HOME;
const webAssetsDir = process.env.KIMI_WEB_ASSETS_DIR;

const server = await startServer({
  host: '127.0.0.1',
  port,
  homeDir,
  serverVersion: '2.10.2',
  clientKind: 'cli',
  hostIdentity: {
    productName: 'kimi-code-cli',
    version: '2.10.2',
    platform: 'linux',
    userAgentSuffix: 'web',
  },
  insecureNoTls: true,
  disableAuth: true,
  skipInstanceRegistry: true,
  disableHostCheck: true,
  telemetry: false,
  logLevel: (process.env.KIMI_LOG_LEVEL as 'info' | 'debug' | 'warn' | 'error') || 'info',
  webAssetsDir,
});

process.stdout.write(`KIMI_SERVER_READY http://${server.host}:${server.port}\n`);

async function shutdown() {
  try {
    await server.close();
  } finally {
    process.exit(0);
  }
}
process.on('SIGTERM', () => void shutdown());
process.on('SIGINT', () => void shutdown());
