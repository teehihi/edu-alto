package com.edualto.common.config;

import java.sql.Connection;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import com.edualto.course.repository.CourseRepository;

/**
 * Idempotently seeds realistic sample courses, assessments, learning progress, and engagement data.
 * Runs in non-test environments when enabled (default true) and safely mixes with existing data.
 */
@Component
@ConditionalOnProperty(name = "edualto.seed.enabled", havingValue = "true", matchIfMissing = true)
@Order(100)
public class DevDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataInitializer.class);
    private static final String[] SEED_SCRIPT_PATHS = {
        "db/dev-data/seed-dev-courses.sql",
        "db/dev-data/seed-production-demo.sql"
    };

    private final CourseRepository courseRepository;
    private final DataSource dataSource;

    public DevDataInitializer(CourseRepository courseRepository, DataSource dataSource) {
        this.courseRepository = courseRepository;
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("DevDataInitializer: Running idempotent seed scripts (current course count: {})...", courseRepository.count());

        try (Connection connection = dataSource.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            try {
                connection.setAutoCommit(false);
                for (String scriptPath : SEED_SCRIPT_PATHS) {
                    ClassPathResource resource = new ClassPathResource(scriptPath);
                    if (resource.exists()) {
                        try {
                            ScriptUtils.executeSqlScript(connection, resource);
                            connection.commit();
                            log.info("DevDataInitializer: Executed '{}' successfully.", scriptPath);
                        } catch (Exception scriptEx) {
                            connection.rollback();
                            log.error("DevDataInitializer: Error executing '{}'. Rolled back this script.", scriptPath, scriptEx);
                        }
                    }
                }
                log.info("DevDataInitializer: Finished seeding. Course count: {}", courseRepository.count());
            } finally {
                connection.setAutoCommit(originalAutoCommit);
            }
        } catch (Exception ex) {
            log.error("DevDataInitializer: Could not acquire database connection for seeding.", ex);
        }
    }
}
