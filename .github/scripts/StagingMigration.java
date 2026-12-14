import java.io.BufferedReader;
import java.io.InputStreamReader;
import org.flywaydb.core.Flyway;

// Use the same Flyway and PostgreSQL driver versions as the tested LMS jar.
class StagingMigration {
    public static void main(String[] args) throws Exception {
        var input = new BufferedReader(new InputStreamReader(System.in));
        var flyway = Flyway.configure()
                .dataSource(input.readLine(), input.readLine(), input.readLine())
                .locations("filesystem:backend/src/lms/src/main/resources/db/migration")
                .initSql("SET lock_timeout='5s'; SET statement_timeout='120s'")
                .cleanDisabled(true)
                .load();
        if (args[0].equals("check")) {
            var info = flyway.info();
            if (info.current() == null) {
                throw new IllegalStateException("Expected an existing staging database");
            }
            if (info.pending().length > 0) {
                System.exit(10);
            }
        } else if (args[0].equals("migrate")) {
            flyway.migrate();
        } else {
            throw new IllegalArgumentException("Unknown migration command");
        }
        flyway.validate();
        System.out.println("Validated staging schema " + flyway.info().current().getVersion());
    }
}
