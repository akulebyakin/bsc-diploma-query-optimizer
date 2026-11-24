import postcssGlobalData from '@csstools/postcss-global-data';
import postcssCustomMedia from 'postcss-custom-media';

/** Shared breakpoints (ADR 0014): every stylesheet can use @media (--tablet-up) and the other names. */
export default {
  plugins: [postcssGlobalData({ files: ['src/shared/styles/breakpoints.css'] }), postcssCustomMedia()],
};
