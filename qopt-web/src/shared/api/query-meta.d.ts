import '@tanstack/react-query';

declare module '@tanstack/react-query' {
  interface Register {
    queryMeta: {
      /** The caller shows every error itself (e.g. the session check): the interceptor only logs. */
      handlesErrors?: boolean;
      /** A server error is shown in place of the content (ERR-11), not as a page. */
      inlineErrors?: boolean;
    };
    mutationMeta: { handlesErrors?: boolean };
  }
}
