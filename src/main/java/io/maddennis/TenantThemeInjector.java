package io.maddennis;

import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.communication.IndexHtmlResponse;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

/**
 * Puts the tenant's colours into the page head before anything is drawn, so there is no flash of the default colours.
 * The browser bar colour follows the primary colour too.
 */
@Component
public class TenantThemeInjector implements VaadinServiceInitListener {

    private final TenantTheme theme;

    public TenantThemeInjector(TenantTheme theme) { this.theme = theme; }

    @Override
    public void serviceInit(ServiceInitEvent event) {
        event.addIndexHtmlRequestListener(this::inject);
    }

    private void inject(IndexHtmlResponse response) {
        Document doc = response.getDocument();
        doc.head().select("meta[name=theme-color]").remove();
        doc.head().appendElement("meta").attr("name", "theme-color").attr("content", theme.themeColor());
        doc.head().appendElement("style").attr("id", "tenant-theme").appendChild(new DataNode(theme.css()));
    }
}
