package sg.hawkscc.platform.privacy;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.finance.FinanceService;
import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.identity.MemberService;
import sg.hawkscc.platform.identity.Role;

/**
 * Members' PDPA rights in the app (docs/10): download their own data, and ask for their personal
 * data to be erased. Support (superusers) handle erasure requests; completing one erases the
 * member's details through identity, keeping finance and stats history anonymised.
 */
@Service
public class PrivacyService {

    public record Request(UUID id, UUID memberId, String memberName, String reason, String status, String note,
                          Instant createdAt, Instant handledAt) {
    }

    private final PrivacyRepository repo;
    private final MemberService members;
    private final FinanceService finance;
    private final AuditLog audit;
    private final ClubContext club;
    private final TransactionTemplate tx;
    private final Clock clock;

    public PrivacyService(PrivacyRepository repo, MemberService members, FinanceService finance, AuditLog audit,
                          ClubContext club, TransactionTemplate tx, Clock clock) {
        this.repo = repo;
        this.members = members;
        this.finance = finance;
        this.audit = audit;
        this.club = club;
        this.tx = tx;
        this.clock = clock;
    }

    /** Everything the app holds about the member themselves, as one JSON document. */
    public Map<String, Object> export(CurrentMember me) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", clock.instant());
        out.put("club", club.current().name());
        out.put("profile", members.me(me));
        out.put("finance", finance.myStatement(me));
        out.put("availability", repo.availability(me.memberId()));
        out.put("teamSelections", repo.selections(me.memberId()));
        out.put("noticeReplies", repo.noticeReplies(me.memberId()));
        out.put("noticeReactions", repo.noticeReactions(me.memberId()));
        out.put("feedback", repo.feedback(me.memberId()));
        out.put("privacyRequests", myRequests(me));
        out.put("notes", List.of(
                "Feedback you sent anonymously isn't linked to you, so it isn't included.",
                "Cricket statistics are published by SCA and CricHeroes; the Stats tab shows what the club imported."));
        audit.record(club.clubId(), me.memberId(), "privacy.data_exported", "member", me.memberId(), Map.of());
        return out;
    }

    public Request requestErasure(CurrentMember me, String reason) {
        String why = reason == null || reason.isBlank() ? null : reason.strip();
        if (why != null && why.length() > 1000) {
            throw new PrivacyException(HttpStatus.BAD_REQUEST, "Keep the reason under 1000 characters.");
        }
        try {
            UUID id = tx.execute(s -> {
                UUID created = repo.insertRequest(club.clubId(), me.memberId(), why);
                audit.record(club.clubId(), me.memberId(), "privacy.erasure_requested", "privacy_request", created, Map.of());
                return created;
            });
            return view(repo.find(club.clubId(), id).orElseThrow());
        } catch (DuplicateKeyException e) {
            throw new PrivacyException(HttpStatus.CONFLICT, "You've already asked. Support will be in touch.");
        }
    }

    public List<Request> myRequests(CurrentMember me) {
        return repo.requestsOf(me.memberId()).stream().map(PrivacyService::view).toList();
    }

    public List<Request> requests(CurrentMember actor, String status) {
        support(actor);
        if (status != null && !List.of("open", "completed", "declined").contains(status)) {
            throw new PrivacyException(HttpStatus.BAD_REQUEST, "Status must be open, completed or declined.");
        }
        return repo.requests(club.clubId(), status).stream().map(PrivacyService::view).toList();
    }

    /** Erases the member's personal data and closes the request, in one transaction. */
    public Request complete(CurrentMember actor, UUID id, String note) {
        support(actor);
        PrivacyRepository.RequestRow r = open(id);
        tx.executeWithoutResult(s -> {
            members.erase(actor, r.memberId());
            repo.close(id, "completed", actor.memberId(), blankToNull(note));
            audit.record(club.clubId(), actor.memberId(), "privacy.erasure_completed", "privacy_request", id, Map.of());
        });
        return view(repo.find(club.clubId(), id).orElseThrow());
    }

    /** E.g. they owe fees and the committee needs to contact them first; say why in the note. */
    public Request decline(CurrentMember actor, UUID id, String note) {
        support(actor);
        open(id);
        String why = blankToNull(note);
        if (why == null) {
            throw new PrivacyException(HttpStatus.BAD_REQUEST, "Say why the request is declined.");
        }
        tx.executeWithoutResult(s -> {
            repo.close(id, "declined", actor.memberId(), why);
            audit.record(club.clubId(), actor.memberId(), "privacy.erasure_declined", "privacy_request", id, Map.of());
        });
        return view(repo.find(club.clubId(), id).orElseThrow());
    }

    private PrivacyRepository.RequestRow open(UUID id) {
        PrivacyRepository.RequestRow r = repo.find(club.clubId(), id)
                .orElseThrow(() -> new PrivacyException(HttpStatus.NOT_FOUND, "No such request."));
        if (!r.status().equals("open")) {
            throw new PrivacyException(HttpStatus.CONFLICT, "This request was already " + r.status() + ".");
        }
        return r;
    }

    private static void support(CurrentMember actor) {
        if (actor.role() != Role.SUPERUSER) {
            throw new PrivacyException(HttpStatus.FORBIDDEN, "Only support (a superuser) handles privacy requests.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static Request view(PrivacyRepository.RequestRow r) {
        return new Request(r.id(), r.memberId(), r.memberName(), r.reason(), r.status(), r.handledNote(), r.createdAt(),
                r.handledAt());
    }
}
