package com.fitmeet.daily.ingestion;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.daily.DailyUsagePolicy;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.annotation.PersistenceExceptionTranslationPostProcessor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.aop.support.AopUtils;

class NewsRepositoryProxyTest {
    @Test void actualRepositoryProxyExposesTargetDependenciesThroughMethods() throws Exception {
        var jdbc=mock(JdbcTemplate.class);var json=new ObjectMapper();var usage=mock(DailyUsagePolicy.class);
        try(var context=new AnnotationConfigApplicationContext()){
            context.registerBean(PersistenceExceptionTranslationPostProcessor.class);
            context.registerBean(NewsRepository.class,()->new NewsRepository(jdbc,json,usage));context.refresh();
            var proxy=context.getBean(NewsRepository.class);
            assertThat(AopUtils.isCglibProxy(proxy)).isTrue();
            assertThat(proxy.jdbc()).isSameAs(jdbc);assertThat(proxy.json()).isSameAs(json);
            assertThat(proxy.json().readTree(proxy.write(new float[]{1,0,0}))).hasSize(3);
        }
    }
}
