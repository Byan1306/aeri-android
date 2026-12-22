//! Preparation of the original Aeri egui appearance for a future Android egui host.
pub fn install(ctx: &egui::Context, id: &str, light: bool, accent: u32) {
    crate::platform_theme::set_system_appearance(light, accent);
    crate::preset::set_active(id);
    crate::theme::set_mode(ctx, light);
    crate::theme::install_fonts(ctx, "Inter", &[]);
    crate::theme::install_style(ctx);
    // Android controls require a larger minimum interact size; preserve the original style.
    ctx.global_style_mut(|s| s.spacing.interact_size.y = s.spacing.interact_size.y.max(48.0));
}
#[cfg(test)]
mod tests {
    #[test]
    fn original_presets_and_egui_style_load() {
        let ctx = egui::Context::default();
        let presets = crate::preset::all();
        assert!(!presets.is_empty());
        for preset in presets {
            super::install(&ctx, &preset.id, false, 0);
        }
        assert!(ctx.global_style().spacing.interact_size.y >= 48.0);
    }
}
