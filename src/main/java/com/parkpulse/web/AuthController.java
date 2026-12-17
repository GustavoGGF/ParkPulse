package com.parkpulse.web;

import com.parkpulse.domain.AppUser;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.service.PasswordChangeException;
import com.parkpulse.service.PasswordChangeService;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Controlador responsável pelas telas de login e troca obrigatória de senha. */
@Controller
public class AuthController {

    private final PasswordChangeService passwordChangeService;

    public AuthController(PasswordChangeService passwordChangeService) {
        this.passwordChangeService = passwordChangeService;
    }

    /** Exibe a página de login ou redireciona usuários já autenticados. */
    @GetMapping("/login")
    public String loginPage() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return "redirect:/";
        }
        return "pages/login";
    }

    /** Exibe o formulário de troca de senha do usuário autenticado. */
    @GetMapping("/change-password")
    public String changePasswordPage(
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            Model model) {
        model.addAttribute("form", new ChangePasswordForm());
        model.addAttribute("mustChangePassword", userDetails != null && userDetails.isMustChangePassword());
        return "pages/change-password";
    }

    /** Processa a alteração de senha e atualiza o principal na sessão ativa. */
    @PostMapping("/change-password")
    public String submitChangePassword(
            @AuthenticationPrincipal ParkPulseUserDetails userDetails,
            @ModelAttribute("form") ChangePasswordForm form,
            Model model,
            RedirectAttributes redirectAttributes) {
        try {
            AppUser updatedUser = passwordChangeService.changePassword(
                    userDetails.getUsername(),
                    form.getCurrentPassword(),
                    form.getNewPassword(),
                    form.getConfirmPassword());
            refreshSecurityContext(updatedUser);
            redirectAttributes.addFlashAttribute("passwordChanged", true);
            return "redirect:/";
        } catch (PasswordChangeException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("mustChangePassword", userDetails.isMustChangePassword());
            return "pages/change-password";
        }
    }

    private void refreshSecurityContext(AppUser updatedUser) {
        ParkPulseUserDetails updatedDetails = new ParkPulseUserDetails(updatedUser);
        Authentication refreshedAuth = UsernamePasswordAuthenticationToken.authenticated(
                updatedDetails,
                updatedDetails.getPassword(),
                updatedDetails.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(refreshedAuth);
    }
}
