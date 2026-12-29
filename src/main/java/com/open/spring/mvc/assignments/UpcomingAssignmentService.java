package com.open.spring.mvc.assignments;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.open.spring.mvc.groups.Groups;
import com.open.spring.mvc.groups.GroupsJpaRepository;
import com.open.spring.mvc.person.Person;

import lombok.RequiredArgsConstructor;

/** What a person's courses have due soon, and whether they have handed each one in. */
@Service
@RequiredArgsConstructor
public class UpcomingAssignmentService {

    /** Work not handed in stays listed this many days after its due date. */
    static final int OVERDUE_DAYS = 7;

    /** The two formats saved in Assignment.dueDate: auto-created lessons, and the tracker's date field. */
    private static final List<DateTimeFormatter> DUE_DATE_FORMATS =
            List.of(DateTimeFormatter.ofPattern("M/d/yyyy"), DateTimeFormatter.ISO_LOCAL_DATE);

    /** contentUrl is the lesson page, null for an assignment made by hand. */
    public record UpcomingAssignment(Long id, String name, String contentUrl, LocalDate dueDate, List<String> courses,
            Double points, boolean submitted, boolean overdue) {
    }

    private final AssignmentJpaRepository assignmentRepo;
    private final AssignmentSubmissionJPA submissionRepo;
    private final GroupsJpaRepository groupsRepo;
    private final AssignmentCourseSyncService courseSyncService;

    /**
     * Open assignments of the person's courses due from today to {@code days} days ahead, and overdue ones
     * they have not handed in, by due date. A due date that is not a date leaves its assignment out.
     */
    @Transactional(readOnly = true)
    public List<UpcomingAssignment> upcoming(Person person, LocalDate today, int days) {
        // Work handed in by one of the person's groups counts as theirs
        List<Long> submitterIds = new ArrayList<>(List.of(person.getId()));
        groupsRepo.findGroupsByPersonId(person.getId()).stream().map(Groups::getId).forEach(submitterIds::add);
        Set<Long> submittedIds = new HashSet<>(submissionRepo.findAssignmentIdsBySubmitterIdIn(submitterIds));

        List<UpcomingAssignment> upcoming = new ArrayList<>();
        for (Assignment assignment : assignmentRepo.findOpenInCoursesOf(person.getId())) {
            LocalDate due = parseDueDate(assignment.getDueDate()).orElse(null);
            boolean submitted = submittedIds.contains(assignment.getId());
            if (due == null || due.isAfter(today.plusDays(days))
                    || due.isBefore(submitted ? today : today.minusDays(OVERDUE_DAYS))) {
                continue;
            }
            upcoming.add(new UpcomingAssignment(assignment.getId(), assignment.getName(), assignment.getContentUrl(), due,
                    courseSyncService.courseCodesOf(assignment), assignment.getPoints(), submitted, due.isBefore(today)));
        }
        upcoming.sort(Comparator.comparing(UpcomingAssignment::dueDate).thenComparing(UpcomingAssignment::id));
        return upcoming;
    }

    static Optional<LocalDate> parseDueDate(String dueDate) {
        for (DateTimeFormatter format : DUE_DATE_FORMATS) {
            try {
                return Optional.of(LocalDate.parse(dueDate == null ? "" : dueDate.trim(), format));
            } catch (DateTimeParseException e) {
                // Try the next format
            }
        }
        return Optional.empty();
    }
}
