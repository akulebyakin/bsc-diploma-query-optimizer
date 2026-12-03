Explain problem {{problemId}}, an N+1 query. Read it with get_problem. Say which statement repeats, how many times
in one request, from which place in code, and which ORM pattern usually causes it (a lazy association loaded in a
loop). Describe the usual fixes (a join fetch, an entity graph, batch fetching) and say what the platform's
suggestion is and what its latest verification says.
