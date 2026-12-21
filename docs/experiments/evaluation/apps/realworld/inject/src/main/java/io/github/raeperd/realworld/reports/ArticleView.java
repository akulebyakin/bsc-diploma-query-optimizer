package io.github.raeperd.realworld.reports;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

/** Injected defect R-I4 (C06): sequence with allocationSize = 1. */
@Entity
@Table(name = "article_views")
public class ArticleView {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "article_view_seq")
    @SequenceGenerator(name = "article_view_seq", sequenceName = "article_view_seq", allocationSize = 1)
    private Long id;

    private Long articleId;

    private String source;

    protected ArticleView() {
    }

    public ArticleView(Long articleId, String source) {
        this.articleId = articleId;
        this.source = source;
    }
}
