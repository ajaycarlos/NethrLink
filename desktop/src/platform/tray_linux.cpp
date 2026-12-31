#include "platform/tray.hpp"

#ifdef NETHRLINK_HAS_APPINDICATOR
#include <gtk/gtk.h>
#include <libayatana-appindicator/app-indicator.h>
#endif
#ifdef NETHRLINK_HAS_GIO
#include <gio/gio.h>
#endif

namespace nethrlink::desktop {

namespace {

class LinuxTrayIcon final : public ITrayIcon {
public:
    bool initialize(const TrayCallbacks& callbacks, const std::string& assets_dir) override {
        callbacks_ = callbacks;
        assets_dir_ = assets_dir;
#ifdef NETHRLINK_HAS_APPINDICATOR
        if (initialized_) return true;
        if (!gtk_init_check(nullptr, nullptr)) {
            return false;
        }

        std::string icon_path = assets_dir_ + "/icons/tray_idle.png";
        indicator_ = app_indicator_new(
            "nethrlink-tray",
            icon_path.c_str(),
            APP_INDICATOR_CATEGORY_APPLICATION_STATUS
        );
        if (!indicator_) return false;

        app_indicator_set_status(indicator_, APP_INDICATOR_STATUS_ACTIVE);
        app_indicator_set_icon_theme_path(indicator_, (assets_dir_ + "/icons").c_str());
        app_indicator_set_icon_full(indicator_, "tray_idle", "NethrLink Idle");

        menu_ = gtk_menu_new();

        auto add_item = [&](const char* label, GCallback cb) -> GtkWidget* {
            GtkWidget* item = gtk_menu_item_new_with_label(label);
            g_signal_connect(item, "activate", cb, this);
            gtk_menu_shell_append(GTK_MENU_SHELL(menu_), item);
            gtk_widget_show(item);
            return item;
        };

        add_item("Open NethrLink", G_CALLBACK(+[](GtkMenuItem*, gpointer user_data) {
            auto* self = static_cast<LinuxTrayIcon*>(user_data);
            if (self->callbacks_.on_show_window) self->callbacks_.on_show_window();
        }));
        reclaim_item_ = add_item("Reclaim Control (Ctrl+Alt+Shift+Esc)", G_CALLBACK(+[](GtkMenuItem*, gpointer user_data) {
            auto* self = static_cast<LinuxTrayIcon*>(user_data);
            if (self->state_ == TrayState::ActiveRemote && self->callbacks_.on_reclaim_control) {
                self->callbacks_.on_reclaim_control();
            }
        }));
        gtk_widget_set_sensitive(reclaim_item_, FALSE);
        snap_item_ = add_item("Snap to PC", G_CALLBACK(+[](GtkMenuItem*, gpointer user_data) {
            auto* self = static_cast<LinuxTrayIcon*>(user_data);
            if (self->state_ == TrayState::ActiveRemote && self->callbacks_.on_reclaim_control) {
                self->callbacks_.on_reclaim_control();
            }
        }));
        gtk_widget_set_sensitive(snap_item_, FALSE);
        add_item("Disconnect All Devices", G_CALLBACK(+[](GtkMenuItem*, gpointer user_data) {
            auto* self = static_cast<LinuxTrayIcon*>(user_data);
            if (self->callbacks_.on_disconnect_all) self->callbacks_.on_disconnect_all();
        }));

        GtkWidget* sep = gtk_separator_menu_item_new();
        gtk_menu_shell_append(GTK_MENU_SHELL(menu_), sep);
        gtk_widget_show(sep);

        add_item("Quit NethrLink", G_CALLBACK(+[](GtkMenuItem*, gpointer user_data) {
            auto* self = static_cast<LinuxTrayIcon*>(user_data);
            if (self->callbacks_.on_quit) self->callbacks_.on_quit();
        }));

        app_indicator_set_menu(indicator_, GTK_MENU(menu_));
        g_object_ref_sink(menu_);
        initialized_ = true;
#endif
        return true;
    }

    void set_state(TrayState state, const std::string& tooltip) override {
#ifdef NETHRLINK_HAS_APPINDICATOR
        state_ = state;
        if (!initialized_ || !indicator_) return;
        const char* icon_name = "tray_idle";
        if (state == TrayState::ActiveRemote) icon_name = "tray_active";
        else if (state == TrayState::Disconnected) icon_name = "tray_disconnected";
        app_indicator_set_icon_full(indicator_, icon_name, tooltip.c_str());
        const gboolean remote_active = (state == TrayState::ActiveRemote) ? TRUE : FALSE;
        if (reclaim_item_) gtk_widget_set_sensitive(reclaim_item_, remote_active);
        if (snap_item_) gtk_widget_set_sensitive(snap_item_, remote_active);
#else
        state_ = state;
        (void)tooltip;
#endif
    }

    void poll_events() override {
#ifdef NETHRLINK_HAS_APPINDICATOR
        if (!initialized_) return;
        while (gtk_events_pending()) {
            gtk_main_iteration_do(FALSE);
        }
#endif
    }

    void shutdown() override {
#ifdef NETHRLINK_HAS_APPINDICATOR
        if (indicator_) {
            app_indicator_set_status(indicator_, APP_INDICATOR_STATUS_PASSIVE);
            for (int i = 0; i < 32 && g_main_context_iteration(nullptr, FALSE); ++i) {
            }
            while (gtk_events_pending()) {
                gtk_main_iteration_do(FALSE);
            }
            g_object_unref(indicator_);
            indicator_ = nullptr;
        }
        if (menu_) {
            if (GTK_IS_WIDGET(menu_)) {
                gtk_widget_destroy(menu_);
            }
            g_object_unref(menu_);
            menu_ = nullptr;
            reclaim_item_ = nullptr;
            snap_item_ = nullptr;
        }
        for (int i = 0; i < 32 && g_main_context_iteration(nullptr, FALSE); ++i) {
        }
        while (gtk_events_pending()) {
            gtk_main_iteration_do(FALSE);
        }
#ifdef NETHRLINK_HAS_GIO
        if (GDBusConnection* bus = g_bus_get_sync(G_BUS_TYPE_SESSION, nullptr, nullptr)) {
            g_dbus_connection_flush_sync(bus, nullptr, nullptr);
            g_object_unref(bus);
        }
#endif
        initialized_ = false;
#endif
    }

private:
    TrayCallbacks callbacks_;
    std::string assets_dir_;
    TrayState state_ = TrayState::Disconnected;
#ifdef NETHRLINK_HAS_APPINDICATOR
    AppIndicator* indicator_ = nullptr;
    GtkWidget* menu_ = nullptr;
    GtkWidget* reclaim_item_ = nullptr;
    GtkWidget* snap_item_ = nullptr;
    bool initialized_ = false;
#endif
};

} // namespace

std::unique_ptr<ITrayIcon> create_platform_tray() {
    return std::make_unique<LinuxTrayIcon>();
}

} // namespace nethrlink::desktop
