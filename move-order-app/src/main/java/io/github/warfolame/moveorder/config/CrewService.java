package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.domain.Crew;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.CrewNotFound;
import io.github.warfolame.moveorder.domain.CrewOnDay;
import io.github.warfolame.moveorder.domain.DuplicateCrew;
import io.github.warfolame.moveorder.persistence.CrewJdbc;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The crews. Everybody reads them (a dispatcher picks one); only a manager adds a crew or takes one
 * off the road, here and on the URL.
 */
@Service
public class CrewService {

    private static final Logger log = LoggerFactory.getLogger(CrewService.class);

    private final CrewJdbc crews;

    public CrewService(CrewJdbc crews) {
        this.crews = crews;
    }

    /** @param day {@code null}: no free/busy column */
    public List<CrewOnDay> list(LocalDate day) {
        Set<CrewId> busy = day == null ? Set.of() : crews.busyOn(day);
        return crews.findAll().stream()
                .map(crew -> new CrewOnDay(crew, day == null ? null : crew.active() && !busy.contains(crew.id())))
                .toList();
    }

    /** @throws DuplicateCrew if a crew has this name */
    @Transactional
    @PreAuthorize("hasRole('" + Roles.MANAGER + "')")
    public Crew create(String name, int size, String truck, String actor) {
        Crew crew = new Crew(CrewId.newId(), name, size, truck, true);
        crews.insert(crew);
        log.info("crew {} ({} movers) added by {}", crew.name(), crew.size(), actor);
        return crew;
    }

    /**
     * An inactive crew keeps its bookings and history, and gets no new moves.
     *
     * @throws CrewNotFound if no crew has this id
     */
    @Transactional
    @PreAuthorize("hasRole('" + Roles.MANAGER + "')")
    public Crew setActive(CrewId id, boolean active, String actor) {
        Crew crew = crews.findById(id).orElseThrow(() -> new CrewNotFound(id)).withActive(active);
        crews.updateActive(crew);
        log.info("crew {} {} by {}", crew.name(), active ? "activated" : "deactivated", actor);
        return crew;
    }
}
