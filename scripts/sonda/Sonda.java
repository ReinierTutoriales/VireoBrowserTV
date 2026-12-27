package test.sonda;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.FileWriter;
import org.json.JSONObject;

/** A bare WebView that writes down what the platform tells an app about each request. Blocks nothing. */
public class Sonda extends Activity {
    private FileWriter out;

    private synchronized WebResourceResponse note(WebResourceRequest request, boolean worker) {
        try {
            JSONObject line = new JSONObject();
            line.put("url", request.getUrl().toString());
            line.put("method", request.getMethod());
            line.put("main", request.isForMainFrame());
            line.put("worker", worker);
            line.put("headers", new JSONObject(request.getRequestHeaders()));
            out.write(line + "\n");
            out.flush();
        } catch (Exception ignored) { }
        return null;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try { out = new FileWriter(getFilesDir() + "/requests.jsonl"); } catch (Exception e) { throw new RuntimeException(e); }
        WebView.setWebContentsDebuggingEnabled(true);
        WebView view = new WebView(this);
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setDomStorageEnabled(true);
        view.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return note(r, false); }
        });
        ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest r) { return note(r, true); }
        });
        view.addJavascriptInterface(new Object() { @JavascriptInterface public String ping() { return "pong"; } }, "puenteDeSonda");
        setContentView(view);
        view.loadUrl("about:blank");
    }
}
