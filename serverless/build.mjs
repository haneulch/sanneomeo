import { build } from 'esbuild';

await build({
  entryPoints: ['serverless/entry.ts'], outfile: 'supabase/functions/sanneomeo/index.js',
  bundle: true, format: 'esm', platform: 'neutral', target: 'es2022',
  plugins: [{
    name: 'edge-runtime',
    setup(builder) {
      builder.onResolve({ filter: /^(server-only|next\/server)$/ }, ({ path }) => ({ path, namespace: 'edge' }));
      builder.onLoad({ filter: /.*/, namespace: 'edge' }, ({ path }) => ({
        contents: path === 'server-only' ? '' : 'export const NextResponse = Response;',
      }));
    },
  }],
  define: { 'process.env.DATA_GO_KR_KEY': 'publicDataKey' },
  banner: { js: 'const publicDataKey = Deno.env.get("DATA_GO_KR_KEY") || "";' },
});
