package sg.hawkscc.platform.identity.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.identity.AuthService;
import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.identity.MemberService;
import sg.hawkscc.platform.identity.MemberView;
import sg.hawkscc.platform.identity.TwoFactorService;

/** The signed-in member's own account. */
@RestController
@RequestMapping("/api/me")
class MeController {

    private final MemberService members;
    private final AuthService auth;
    private final TwoFactorService twoFactor;

    MeController(MemberService members, AuthService auth, TwoFactorService twoFactor) {
        this.members = members;
        this.auth = auth;
        this.twoFactor = twoFactor;
    }

    record Code(@NotBlank @Size(max = 20) String code) {
    }

    /** Whether two-step sign-in is on, whether you must have it, and whether admin features are locked. */
    @GetMapping("/two-factor")
    TwoFactorService.Status twoFactor(@AuthenticationPrincipal CurrentMember me) {
        return twoFactor.status(me);
    }

    /** Step 1: a new secret to add to your authenticator app. */
    @PostMapping("/two-factor/setup")
    TwoFactorService.Setup setUpTwoFactor(@AuthenticationPrincipal CurrentMember me) {
        return twoFactor.startSetup(me);
    }

    /** Step 2: the first code from the app turns it on. Returns recovery codes, shown only this once. */
    @PostMapping("/two-factor/enable")
    TwoFactorService.RecoveryCodes enableTwoFactor(@AuthenticationPrincipal CurrentMember me, @Valid @RequestBody Code body) {
        return twoFactor.enable(me, body.code());
    }

    /** Players only: admins and superusers must keep it on. */
    @PostMapping("/two-factor/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableTwoFactor(@AuthenticationPrincipal CurrentMember me, @Valid @RequestBody Code body) {
        twoFactor.disable(me, body.code());
    }

    record ProfileChanges(@Size(min = 1, max = 80) String displayName, @Size(max = 30) String phone) {
    }

    record PasswordChange(@NotBlank @Size(max = 200) String currentPassword,
                          @NotBlank @Size(max = 200) String newPassword) {
    }

    @GetMapping
    MemberView me(@AuthenticationPrincipal CurrentMember me) {
        return members.me(me);
    }

    @PatchMapping
    MemberView update(@AuthenticationPrincipal CurrentMember me, @Valid @RequestBody ProfileChanges body) {
        return members.updateMe(me, new MemberService.Changes(null, body.displayName(), body.phone()));
    }

    /** Signs out your other devices; this one stays signed in. */
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@AuthenticationPrincipal CurrentMember me, @Valid @RequestBody PasswordChange body) {
        auth.changePassword(me, body.currentPassword(), body.newPassword());
    }
}
