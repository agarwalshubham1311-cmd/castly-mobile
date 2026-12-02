package com.castly.support;

import com.castly.api.DatabaseConfiguration;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.*;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name="castly.support.retention-worker-enabled",havingValue="true")
public class RetentionConfiguration {
  @Bean(destroyMethod="close")
  RetentionWorker retentionWorker(@Value("${castly.support.retention-url:}") String url,
      @Value("${castly.support.retention-user:}") String user,@Value("${castly.support.retention-password:}") String password,
      @Value("${castly.support.retention-policy-approved:false}") boolean reviewed) {
    if(!reviewed)throw new IllegalStateException("Retention policy review is required before enabling cleanup");
    if(!user.matches("castly_retention_worker(?:\\.[a-zA-Z0-9_-]+)?")||password.isBlank())throw new IllegalStateException("Dedicated retention credentials required");
    DatabaseConfiguration.validate(url,user.replace("castly_retention_worker","castly_api"));
    var pool=new HikariDataSource();pool.setJdbcUrl(url);pool.setUsername(user);pool.setPassword(password);pool.setPoolName("castly-retention");pool.setMaximumPoolSize(2);pool.setConnectionTimeout(10000);
    try{return new RetentionWorker(pool);}catch(RuntimeException error){pool.close();throw error;}
  }
  @Bean RetentionTick retentionTick(RetentionWorker worker){return new RetentionTick(worker);}
  static final class RetentionTick {
    private final RetentionWorker worker;private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(RetentionTick.class);
    RetentionTick(RetentionWorker worker){this.worker=worker;}
    @Scheduled(initialDelay=60000,fixedDelay=60000)
    void run(){try{worker.tick();}catch(RuntimeException error){
      String state="unknown";for(Throwable t=error;t!=null;t=t.getCause())if(t instanceof java.sql.SQLException sql){state=sql.getSQLState();break;}
      log.warn("Retention operation failed sqlstate={} exception_class={}",state,error.getClass().getSimpleName());
    }}
  }
}
