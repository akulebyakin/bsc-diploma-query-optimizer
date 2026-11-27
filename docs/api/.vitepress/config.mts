// Documentation site of the API (docs/api/strategy.md, issue #206): the Markdown of docs/api, the reference pages
// rendered by Redocly (scripts/build-reference.mjs) and the example files. `npm run site:build` fails on a dead link.
import { posix } from 'node:path';
import { defineConfig } from 'vitepress';
import { withMermaid } from 'vitepress-plugin-mermaid';

const REPOSITORY = 'https://github.com/akulebyakin/bsc-diploma-query-optimizer';
const SOURCE = `${REPOSITORY}/blob/main/docs/api/`;
const TREE = `${REPOSITORY}/tree/main/docs/api/`;
/** Rendered reference pages (public/reference/*.html) of the OpenAPI documents. */
const RENDERED: Record<string, string> = {
  'openapi.yaml': '/reference/web-api.html',
  'reference/ingest.openapi.yaml': '/reference/ingest-api.html',
};

/**
 * Links in the Markdown are written for the repository (GitHub renders them too). On the site, a link to an OpenAPI
 * document opens its rendered page, a link to a file or folder outside the pages opens it on GitHub, and links to the
 * example files stay (they are copied to public/examples).
 */
function siteLink(href: string, page: string): string {
  if (/^[a-z]+:|^#|^\//i.test(href)) return href;
  const [path, hash = ''] = href.split('#');
  const target = posix.normalize(posix.join(posix.dirname(page), path));
  // site-absolute paths; VitePress adds the base path
  if (RENDERED[target]) return RENDERED[target];
  if (target === 'README.md') return '/'; // the README is the home page (rewrites)
  if (target.startsWith('..')) {
    const outside = posix.normalize(posix.join('docs/api', target));
    return `${REPOSITORY}/${path.endsWith('/') ? 'tree' : 'blob'}/main/${outside}${hash ? `#${hash}` : ''}`;
  }
  if (target.startsWith('examples/') && target.endsWith('.json')) return href;
  if (path.endsWith('/') || !/\.(md|html)$/.test(path)) {
    return (path.endsWith('/') ? TREE : SOURCE) + target + (hash ? `#${hash}` : '');
  }
  return href;
}

const base = process.env.DOCS_BASE ?? '/';

export default withMermaid(
  defineConfig({
    title: 'Query Optimizer Platform API',
    description: 'Reference, guides and contracts of the Query Optimizer Platform API',
    base,
    lang: 'en',
    cleanUrls: false,
    rewrites: { 'README.md': 'index.md' },
    srcExclude: ['node_modules/**', 'lint-tests/**', 'public/**'],
    lastUpdated: false,
    markdown: {
      config(md) {
        const defaultRender =
          md.renderer.rules.link_open ?? ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options));
        md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
          const href = tokens[idx].attrGet('href');
          if (href) {
            const rewritten = siteLink(href, env.relativePath ?? '');
            tokens[idx].attrSet('href', rewritten);
            if (rewritten.startsWith('http')) tokens[idx].attrSet('target', '_blank');
          }
          return defaultRender(tokens, idx, options, env, self);
        };
      },
    },
    themeConfig: {
      nav: [
        { text: 'Guides', link: '/guides/getting-started' },
        { text: 'Reference', link: '/reference/web-api.html', target: '_self' },
        { text: 'Changelog', link: '/CHANGELOG' },
      ],
      sidebar: [
        { text: 'Start', items: [
          { text: 'Home', link: '/' },
          { text: 'Getting started', link: '/guides/getting-started' },
          { text: 'Tutorial: verify a suggestion', link: '/guides/tutorial-verify-a-suggestion' },
        ] },
        { text: 'Concepts', items: [
          { text: 'Overview and diagrams', link: '/guides/overview' },
          { text: 'Authentication and authorization', link: '/guides/authentication' },
        ] },
        { text: 'Reference', items: [
          { text: 'Web API (OpenAPI)', link: '/reference/web-api.html', target: '_self' },
          { text: 'Ingest API (OpenAPI)', link: '/reference/ingest-api.html', target: '_self' },
          { text: 'Errors', link: '/reference/errors' },
          { text: 'Pagination, filtering, sorting', link: '/reference/pagination' },
          { text: 'Long-running operations', link: '/reference/long-running-operations' },
          { text: 'Idempotency and concurrency', link: '/reference/idempotency-and-concurrency' },
          { text: 'Caching and rate limits', link: '/reference/caching-and-rate-limits' },
          { text: 'Versioning and deprecation', link: '/reference/versioning' },
        ] },
        { text: 'Project', items: [
          { text: 'Changelog', link: '/CHANGELOG' },
          { text: 'Documentation strategy', link: '/strategy' },
        ] },
      ],
      search: { provider: 'local' },
      socialLinks: [{ icon: 'github', link: REPOSITORY }],
      outline: [2, 3],
      footer: { message: 'Diploma project; generated from docs/api of the repository.' },
    },
  }),
);
