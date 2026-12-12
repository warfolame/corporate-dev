package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.domain.ReportSummary;
import io.github.warfolame.moveorder.persistence.ReportJdbc;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The manager's report: money and the week ahead. Manager only, here and on the URL. */
@Service
public class ReportService {

    /** The upcoming list covers today and the next seven days. */
    static final int DAYS_AHEAD = 7;

    private final ReportJdbc reports;
    private final Clock clock;

    public ReportService(ReportJdbc reports, Clock clock) {
        this.reports = reports;
        this.clock = clock;
    }

    /** One read-only transaction: every number is from the same moment. */
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('" + Roles.MANAGER + "')")
    public ReportSummary summary() {
        return reports.summary(LocalDate.now(clock), DAYS_AHEAD);
    }
}
