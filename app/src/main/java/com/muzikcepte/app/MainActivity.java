package com.muzikcepte.app;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.DownloadManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import android.speech.RecognizerIntent;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import android.util.Base64;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.WebViewAssetLoader;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import com.onesignal.Continue;
import com.onesignal.OneSignal;

import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    public static MainActivity instance;
    public BackgroundAudioWebView webView;
    private ProgressBar progressBar;
    private FrameLayout adViewContainer;

    // AdMob IDs
    public static final String ADMOB_BANNER_ID = "ca-app-pub-6369758923216272/1294823146";
    public static final String ADMOB_INTERSTITIAL_ID = "ca-app-pub-6369758923216272/2251400339";
    public static final String ADMOB_REWARDED_ID = "ca-app-pub-6369758923216272/9604558008";

    // Google Play Billing Product ID
    public static final String PRODUCT_ID_YEARLY = "muzikcepte_vip_yearly";
    public static final String PRODUCT_ID_MONTHLY = "muzikcepte_vip_monthly";
    public static final String PRODUCT_ID_LIFETIME = "muzikcepte_vip_lifetime";
    public static final String PRODUCT_ID_LIFETIME_LEGACY = "muzikcepte_vip_reklamsiz";
    public static final String PRODUCT_ID_WEEKLY = "muzikcepte_vip_weekly";
    public static final String PRODUCT_ID_VIP = PRODUCT_ID_YEARLY;

    private AdView adView;
    private InterstitialAd mInterstitialAd;
    private RewardedAd mRewardedAd;
    private BillingClient billingClient;
    private ProductDetails vipProductDetails;
    private final java.util.Map<String, ProductDetails> productDetailsMap = new java.util.concurrent.ConcurrentHashMap<>();

    private int trackChangeCounter = 0;
    private boolean isFirstInteractionDone = false;
    private long lastInterstitialShowTime = System.currentTimeMillis();
    private boolean isVip = false;
    private long rewardedAdFreeUntil = 0;
    private SharedPreferences prefs;
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private ActivityResultLauncher<Intent> voiceSearchLauncher;

    @Override
    protected void onPause() {
        super.onPause();
        if (adView != null) adView.pause();
        if (webView != null) webView.resumeTimers();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (webView != null) webView.resumeTimers();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adView != null) adView.resume();
        checkRewardedExpiration();
    }

    @Override
    protected void onDestroy() {
        if (adView != null) adView.destroy();
        if (billingClient != null) {
            try { billingClient.endConnection(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @SuppressLint({"SetJavaScriptEnabled", "SourceLockedOrientationActivity"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Android 15/16 modern Edge-to-Edge (koyu tema)
        EdgeToEdge.enable(
            this,
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT)
        );
        super.onCreate(savedInstanceState);
        instance = this;

        voiceSearchLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                try {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                        if (matches != null && !matches.isEmpty() && webView != null) {
                            String spoken = matches.get(0).replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ");
                            webView.evaluateJavascript("if(window.onVoiceSongRecognized) window.onVoiceSongRecognized('" + spoken + "');", null);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        );

        prefs = getSharedPreferences("MuzikCeptePrefs", MODE_PRIVATE);
        isVip = prefs.getBoolean("is_vip", false);
        rewardedAdFreeUntil = prefs.getLong("rewarded_until", 0);

        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        adViewContainer = findViewById(R.id.adViewContainer);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainRoot), (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() |
                WindowInsetsCompat.Type.displayCutout()
            );
            v.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return windowInsets;
        });

        // OneSignal & Android 13+ Bildirim İzni
        try {
            OneSignal.getNotifications().requestPermission(true, Continue.with(r -> {}));
        } catch (Exception ignored) {}

        setupWebView();

        // Request Notification permission on Android 13+ (API 33+) for lockscreen / notification controls
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1001);
            }
        }

        // 1. Initialize Google AdMob
        MobileAds.initialize(this, initializationStatus -> {});

        // 2. Setup Ads & Billing
        setupBillingClient();
        if (!isVip && !isRewardedActive()) {
            loadBannerAd();
            loadInterstitialAd();
        }
        loadRewardedAd();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                webView.evaluateJavascript(
                    "if(document.getElementById('timeTravelModal') && document.getElementById('timeTravelModal').classList.contains('active')){ closeTimeTravelModal(); } else if(document.getElementById('carModeOverlay') && document.getElementById('carModeOverlay').classList.contains('active')){ closeCarMode(); } else if(document.getElementById('fullPlayer') && document.getElementById('fullPlayer').classList.contains('active')){ closeFullPlayer(); } else if(window.canGoBackApp && window.canGoBackApp()){ window.goBackApp(); } else { window.AndroidBridge.closeApp(); }",
                    null
                );
            }
        });

        captureAlarmIntent(getIntent());
        webView.loadUrl("https://appassets.androidplatform.net/assets/index.html");
    }

    private boolean pendingAlarmTrigger = false;
    private String pendingAlarmMode = "radio";
    private int pendingAlarmRadioIdx = 0;
    private String pendingAlarmLabel = "MüzikCepte Alarm";

    private void captureAlarmIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra("extra_alarm_trigger", false)) {
            pendingAlarmTrigger = true;
            pendingAlarmMode = intent.getStringExtra("extra_alarm_mode");
            if (pendingAlarmMode == null) pendingAlarmMode = "radio";
            pendingAlarmRadioIdx = intent.getIntExtra("extra_alarm_radio_idx", 0);
            pendingAlarmLabel = intent.getStringExtra("extra_alarm_label");
            if (pendingAlarmLabel == null) pendingAlarmLabel = "MüzikCepte Alarm";
            intent.removeExtra("extra_alarm_trigger");
        }
    }

    private void dispatchPendingAlarmToJs() {
        if (pendingAlarmTrigger && webView != null) {
            pendingAlarmTrigger = false;
            String safeMode = pendingAlarmMode.replace("'", "");
            String safeLabel = pendingAlarmLabel.replace("'", "");
            String js = "if(window.onNativeAlarmTriggered) window.onNativeAlarmTriggered('" + safeMode + "', " + pendingAlarmRadioIdx + ", '" + safeLabel + "');";
            runOnUiThread(() -> webView.evaluateJavascript(js, null));
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureAlarmIntent(intent);
        dispatchPendingAlarmToJs();
    }

    private static final int REQ_AUDIO_SCAN = 1002;

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO_SCAN && grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runDeviceMusicScanAsync();
        } else if (requestCode == REQ_AUDIO_SCAN) {
            Toast.makeText(this, "Telefonundaki MP3 şarkılarını listelemek için ses dosyası izni gerekiyor.", Toast.LENGTH_LONG).show();
        }
    }

    private void runDeviceMusicScanAsync() {
        executor.execute(() -> {
            JSONArray tracks = new JSONArray();
            try {
                String[] proj = {
                        MediaStore.Audio.Media._ID,
                        MediaStore.Audio.Media.TITLE,
                        MediaStore.Audio.Media.ARTIST,
                        MediaStore.Audio.Media.DURATION
                };
                String sel = MediaStore.Audio.Media.IS_MUSIC + " != 0 AND " + MediaStore.Audio.Media.DURATION + " > 15000";
                try (Cursor cursor = getContentResolver().query(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        proj,
                        sel,
                        null,
                        MediaStore.Audio.Media.DATE_ADDED + " DESC"
                )) {
                    if (cursor != null) {
                        int idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                        int titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                        int artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
                        int durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                        int count = 0;
                        while (cursor.moveToNext() && count < 200) {
                            long id = cursor.getLong(idCol);
                            String t = cursor.getString(titleCol);
                            String a = cursor.getString(artistCol);
                            long durMs = cursor.getLong(durCol);
                            if (t == null || t.trim().isEmpty()) continue;
                            if (a == null || a.trim().isEmpty() || "<unknown>".equalsIgnoreCase(a.trim())) a = "Cihaz Müziğim";
                            Uri contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
                            long totalSec = durMs / 1000L;
                            String durStr = String.format(java.util.Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60);

                            JSONObject obj = new JSONObject();
                            obj.put("id", contentUri.toString());
                            obj.put("streamUrl", contentUri.toString());
                            obj.put("title", t.trim());
                            obj.put("artist", a.trim());
                            obj.put("duration", durStr);
                            obj.put("art", "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=300");
                            obj.put("thumb", "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=300");
                            obj.put("badge", "📂 Cihazım");
                            tracks.put(obj);
                            count++;
                        }
                    }
                }
            } catch (Throwable e) {
                e.printStackTrace();
            }
            final String jsonOut = tracks.toString();
            runOnUiThread(() -> {
                if (webView != null) {
                    webView.evaluateJavascript("if(window.onDeviceMusicScanned) window.onDeviceMusicScanned(" + jsonOut + ");", null);
                }
            });
        });
    }

    // ==========================================
    // Media Playback Notification Callbacks
    // ==========================================
        public void stopAudioEngine() {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if(window.stopAudio) window.stopAudio();", null);
            }
        });
    }

    public void togglePlayPause() {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if(window.togglePlay) window.togglePlay();", null);
            }
        });
    }

    public void playNextTrack() {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if(window.nextTrack) window.nextTrack();", null);
            }
        });
    }

    public void playPrevTrack() {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if(window.prevTrack) window.prevTrack();", null);
            }
        });
    }

    public void seekToPosition(long posMs) {
        runOnUiThread(() -> {
            if (webView != null) {
                double sec = posMs / 1000.0;
                webView.evaluateJavascript("if(window.seekToSeconds) window.seekToSeconds(" + sec + ");", null);
            }
        });
    }

    public void updateJsRadioState(boolean isPlaying) {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if(window.onNativeRadioState) window.onNativeRadioState(" + isPlaying + ");", null);
            }
        });
    }

    public void updatePlaybackProgress(long currentSec, long durationSec) {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if(window.onNativeProgress) window.onNativeProgress(" + currentSec + ", " + durationSec + ");", null);
            }
        });
    }

    public void updateJsTrackState(boolean isPlaying, long durationMs) {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript("if(window.onNativeTrackState) window.onNativeTrackState(" + isPlaying + ", " + durationMs + ");", null);
            }
        });
    }

    // ==========================================
    // AdMob Banner, Interstitial, Rewarded
    // ==========================================
    private boolean isRewardedActive() {
        return System.currentTimeMillis() < rewardedAdFreeUntil;
    }

    private void checkRewardedExpiration() {
        if (!isVip && isRewardedActive()) {
            if (adViewContainer != null) adViewContainer.setVisibility(View.GONE);
        } else if (!isVip && !isRewardedActive()) {
            if (adView == null) {
                loadBannerAd();
            } else if (adViewContainer != null && adViewContainer.getVisibility() != View.VISIBLE) {
                adViewContainer.setVisibility(View.VISIBLE);
            }
        }
    }

    private void loadBannerAd() {
        if (isVip || isRewardedActive()) return;
        runOnUiThread(() -> {
            try {
                if (adViewContainer == null) return;
                adView = new AdView(this);
                adView.setAdUnitId(ADMOB_BANNER_ID);
                adView.setAdSize(AdSize.BANNER);
                adViewContainer.removeAllViews();
                adViewContainer.addView(adView);

                AdRequest adRequest = new AdRequest.Builder().build();
                adView.setAdListener(new com.google.android.gms.ads.AdListener() {
                    @Override
                    public void onAdLoaded() {
                        super.onAdLoaded();
                        if (!isVip && !isRewardedActive()) {
                            adViewContainer.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                        super.onAdFailedToLoad(loadAdError);
                    }
                });
                adView.loadAd(adRequest);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    private void loadInterstitialAd() {
        if (isVip || isRewardedActive()) return;
        AdRequest adRequest = new AdRequest.Builder().build();
        InterstitialAd.load(this, ADMOB_INTERSTITIAL_ID, adRequest,
            new InterstitialAdLoadCallback() {
                @Override
                public void onAdLoaded(@NonNull InterstitialAd interstitialAd) {
                    mInterstitialAd = interstitialAd;
                    mInterstitialAd.setFullScreenContentCallback(new FullScreenContentCallback() {
                        @Override
                        public void onAdDismissedFullScreenContent() {
                            mInterstitialAd = null;
                            loadInterstitialAd();
                            runOnUiThread(() -> {
                                if (webView != null) {
                                    webView.evaluateJavascript("if(window.showAdFreeNudge) window.showAdFreeNudge();", null);
                                }
                            });
                        }

                        @Override
                        public void onAdFailedToShowFullScreenContent(@NonNull com.google.android.gms.ads.AdError adError) {
                            mInterstitialAd = null;
                            loadInterstitialAd();
                        }
                    });
                }

                @Override
                public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                    mInterstitialAd = null;
                }
            });
    }

    private void handleFirstClickAd() {
        if (isVip || isRewardedActive()) return;
        if (!isFirstInteractionDone) {
            isFirstInteractionDone = true;
            runOnUiThread(() -> {
                if (mInterstitialAd != null) {
                    mInterstitialAd.show(MainActivity.this);
                } else {
                    loadInterstitialAd();
                    if (webView != null) {
                        webView.evaluateJavascript("if(window.showAdFreeNudge) window.showAdFreeNudge();", null);
                    }
                }
            });
        }
    }

    private void triggerTrackChangeAd() {
        if (isVip || isRewardedActive()) return;
        if (!isFirstInteractionDone) {
            handleFirstClickAd();
            return;
        }
        trackChangeCounter++;
        // Tatlı bir rahatsızlık: İlk tıklamadan sonra her 3 şarkıda bir geçiş reklamı
        if (trackChangeCounter >= 3) {
            trackChangeCounter = 0;
            runOnUiThread(() -> {
                if (mInterstitialAd != null) {
                    mInterstitialAd.show(MainActivity.this);
                } else {
                    loadInterstitialAd();
                }
            });
        }
    }

    private void loadRewardedAd() {
        AdRequest adRequest = new AdRequest.Builder().build();
        RewardedAd.load(this, ADMOB_REWARDED_ID, adRequest,
            new RewardedAdLoadCallback() {
                @Override
                public void onAdLoaded(@NonNull RewardedAd rewardedAd) {
                    mRewardedAd = rewardedAd;
                    mRewardedAd.setFullScreenContentCallback(new FullScreenContentCallback() {
                        @Override
                        public void onAdDismissedFullScreenContent() {
                            mRewardedAd = null;
                            loadRewardedAd();
                        }
                    });
                }

                @Override
                public void onAdFailedToLoad(@NonNull LoadAdError loadAdError) {
                    mRewardedAd = null;
                }
            });
    }

        private String pendingDlYtId = "";
    private String pendingDlTitle = "";
    private String pendingDlArtist = "";

    public void requestDownloadWithReward(String ytId, String title, String artist) {
        if (isVip) {
            executeDirectDownload(ytId, title, artist);
            return;
        }

        pendingDlYtId = ytId;
        pendingDlTitle = title;
        pendingDlArtist = artist;

        runOnUiThread(() -> {
            if (mRewardedAd != null) {
                mRewardedAd.show(MainActivity.this, rewardItem -> {
                    Toast.makeText(MainActivity.this, "🎉 Video tamamlandı! Şarkı telefonunuza indiriliyor...", Toast.LENGTH_SHORT).show();
                    executeDirectDownload(pendingDlYtId, pendingDlTitle, pendingDlArtist);
                    if (webView != null) {
                        webView.evaluateJavascript("if(window.onDownloadUnlocked) window.onDownloadUnlocked('" + pendingDlYtId + "');", null);
                    }
                });
            } else {
                Toast.makeText(MainActivity.this, "📥 İndirme başlatılıyor...", Toast.LENGTH_SHORT).show();
                executeDirectDownload(ytId, title, artist);
                loadRewardedAd();
            }
        });
    }

        public void executeDirectDownload(String ytId, String title, String artist) {
        runOnUiThread(() -> {
            Toast.makeText(MainActivity.this, "Parçayı favorilerinize ekleyerek dilediğiniz zaman dinleyebilirsiniz.", Toast.LENGTH_SHORT).show();
        });
    }

    public void showRewardedAd() {
        runOnUiThread(() -> {
            if (mRewardedAd != null) {
                mRewardedAd.show(this, rewardItem -> {
                    // 30 Minutes ad-free reward unlocked!
                    rewardedAdFreeUntil = System.currentTimeMillis() + (15 * 60 * 1000L);
                    prefs.edit().putLong("rewarded_until", rewardedAdFreeUntil).apply();

                    if (adViewContainer != null) adViewContainer.setVisibility(View.GONE);
                    Toast.makeText(MainActivity.this, "🎉 Harika! 15 Dakika Boyunca Sıfır Reklamla Kesintisiz Müzik Başladı!", Toast.LENGTH_LONG).show();

                    webView.evaluateJavascript("if(window.onRewardedUnlocked) window.onRewardedUnlocked(900);", null);
                });
            } else {
                Toast.makeText(MainActivity.this, "Ödüllü video hazırlanıyor, lütfen 5 saniye sonra tekrar deneyin.", Toast.LENGTH_SHORT).show();
                loadRewardedAd();
            }
        });
    }

    // ==========================================
    // Google Play Billing (In-App Purchases / VIP)
    // ==========================================
    private final PurchasesUpdatedListener purchasesUpdatedListener = (billingResult, purchases) -> {
        if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null) {
            for (Purchase purchase : purchases) {
                handlePurchase(purchase);
            }
        }
    };

    private void setupBillingClient() {
        PendingPurchasesParams pendingPurchasesParams = PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build();
        billingClient = BillingClient.newBuilder(this)
                .setListener(purchasesUpdatedListener)
                .enablePendingPurchases(pendingPurchasesParams)
                .build();

        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult billingResult) {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    queryAllVipProducts();
                    restorePreviousPurchases();
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                // Auto-retry connection if disconnected
                executor.execute(() -> {
                    try {
                        Thread.sleep(2000);
                        if (billingClient != null && !billingClient.isReady()) {
                            billingClient.startConnection(this);
                        }
                    } catch (Exception ignored) {}
                });
            }
        });
    }

    private void queryAllVipProducts() {
        // 1. In-App Products (Lifetime)
        List<QueryProductDetailsParams.Product> inAppList = new ArrayList<>();
        inAppList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_LIFETIME)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());
        inAppList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_LIFETIME_LEGACY)
                .setProductType(BillingClient.ProductType.INAPP)
                .build());

        billingClient.queryProductDetailsAsync(
            QueryProductDetailsParams.newBuilder().setProductList(inAppList).build(),
            (billingResult, productDetailsResult) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                        && productDetailsResult != null
                        && productDetailsResult.getProductDetailsList() != null) {
                    for (ProductDetails pd : productDetailsResult.getProductDetailsList()) {
                        productDetailsMap.put(pd.getProductId(), pd);
                        vipProductDetails = pd;
                    }
                    syncPricesToWebView();
                }
            }
        );

        // 2. Subscriptions (Yearly & Monthly)
        List<QueryProductDetailsParams.Product> subsList = new ArrayList<>();
        subsList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_YEARLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build());
        subsList.add(QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_MONTHLY)
                .setProductType(BillingClient.ProductType.SUBS)
                .build());

        billingClient.queryProductDetailsAsync(
            QueryProductDetailsParams.newBuilder().setProductList(subsList).build(),
            (billingResult, productDetailsResult) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                        && productDetailsResult != null
                        && productDetailsResult.getProductDetailsList() != null) {
                    for (ProductDetails pd : productDetailsResult.getProductDetailsList()) {
                        productDetailsMap.put(pd.getProductId(), pd);
                    }
                    syncPricesToWebView();
                }
            }
        );
    }

    private void syncPricesToWebView() {
        runOnUiThread(() -> {
            try {
                String yearlyPrice = null;
                ProductDetails yr = productDetailsMap.get(PRODUCT_ID_YEARLY);
                if (yr != null && yr.getSubscriptionOfferDetails() != null && !yr.getSubscriptionOfferDetails().isEmpty()) {
                    ProductDetails.SubscriptionOfferDetails offer = yr.getSubscriptionOfferDetails().get(0);
                    if (offer.getPricingPhases() != null && offer.getPricingPhases().getPricingPhaseList() != null && !offer.getPricingPhases().getPricingPhaseList().isEmpty()) {
                        yearlyPrice = offer.getPricingPhases().getPricingPhaseList().get(0).getFormattedPrice();
                    }
                }
                if (yearlyPrice == null) {
                    ProductDetails lt = productDetailsMap.get(PRODUCT_ID_LIFETIME);
                    if (lt == null) lt = productDetailsMap.get(PRODUCT_ID_LIFETIME_LEGACY);
                    if (lt != null && lt.getOneTimePurchaseOfferDetails() != null) {
                        yearlyPrice = lt.getOneTimePurchaseOfferDetails().getFormattedPrice();
                    }
                }

                String monthlyPrice = null;
                ProductDetails mo = productDetailsMap.get(PRODUCT_ID_MONTHLY);
                if (mo != null && mo.getSubscriptionOfferDetails() != null && !mo.getSubscriptionOfferDetails().isEmpty()) {
                    ProductDetails.SubscriptionOfferDetails offer = mo.getSubscriptionOfferDetails().get(0);
                    if (offer.getPricingPhases() != null && offer.getPricingPhases().getPricingPhaseList() != null && !offer.getPricingPhases().getPricingPhaseList().isEmpty()) {
                        monthlyPrice = offer.getPricingPhases().getPricingPhaseList().get(0).getFormattedPrice();
                    }
                }

                if (webView != null && (yearlyPrice != null || monthlyPrice != null)) {
                    String js = "if(window.updateVipPrices) window.updateVipPrices(" +
                            (yearlyPrice != null ? "'" + yearlyPrice + "'" : "null") + ", " +
                            (monthlyPrice != null ? "'" + monthlyPrice + "'" : "null") + ");";
                    webView.evaluateJavascript(js, null);
                }
            } catch (Exception ignored) {}
        });
    }

    private void restorePreviousPurchases() {
        // Restore In-App purchases
        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
            (billingResult, purchases) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    for (Purchase purchase : purchases) {
                        for (String prodId : purchase.getProducts()) {
                            if ((prodId.equals(PRODUCT_ID_LIFETIME) || prodId.equals(PRODUCT_ID_LIFETIME_LEGACY))
                                    && purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                                activateVipStatus();
                                return;
                            }
                        }
                    }
                }
            }
        );

        // Restore Subscriptions
        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),
            (billingResult, purchases) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    for (Purchase purchase : purchases) {
                        for (String prodId : purchase.getProducts()) {
                            if ((prodId.equals(PRODUCT_ID_YEARLY) || prodId.equals(PRODUCT_ID_MONTHLY) || prodId.equals(PRODUCT_ID_WEEKLY))
                                    && purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                                activateVipStatus();
                                return;
                            }
                        }
                    }
                }
            }
        );
    }

    private void handlePurchase(Purchase purchase) {
        if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
            if (!purchase.isAcknowledged()) {
                AcknowledgePurchaseParams acknowledgePurchaseParams =
                        AcknowledgePurchaseParams.newBuilder()
                                .setPurchaseToken(purchase.getPurchaseToken())
                                .build();
                billingClient.acknowledgePurchase(acknowledgePurchaseParams, billingResult -> {
                    if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                        activateVipStatus();
                    }
                });
            } else {
                activateVipStatus();
            }
        }
    }

    private void activateVipStatus() {
        isVip = true;
        prefs.edit().putBoolean("is_vip", true).apply();
        runOnUiThread(() -> {
            if (adViewContainer != null) adViewContainer.setVisibility(View.GONE);
            Toast.makeText(MainActivity.this, "👑 Tebrikler! VIP Üyeliğiniz Aktif Edildi. Tüm Reklamlar Kaldırıldı!", Toast.LENGTH_LONG).show();
            webView.evaluateJavascript("if(window.onVipActivated) window.onVipActivated();", null);
        });
    }

    public void launchVipPurchase(String plan) {
        runOnUiThread(() -> {
            if (isVip) {
                Toast.makeText(MainActivity.this, "Zaten VIP üyesiniz, tüm reklamlar kapalı!", Toast.LENGTH_SHORT).show();
                return;
            }

            if (billingClient == null || !billingClient.isReady()) {
                Toast.makeText(MainActivity.this, "Google Play bağlantısı yenileniyor, lütfen birkaç saniye sonra tekrar deneyin.", Toast.LENGTH_SHORT).show();
                setupBillingClient();
                return;
            }

            String targetProductId;
            if ("monthly".equalsIgnoreCase(plan)) {
                targetProductId = PRODUCT_ID_MONTHLY;
            } else if ("yearly".equalsIgnoreCase(plan)) {
                targetProductId = PRODUCT_ID_YEARLY;
            } else {
                targetProductId = PRODUCT_ID_YEARLY;
            }

            ProductDetails targetProduct = productDetailsMap.get(targetProductId);
            if (targetProduct == null && ("yearly".equalsIgnoreCase(plan) || "lifetime".equalsIgnoreCase(plan))) {
                targetProduct = productDetailsMap.get(PRODUCT_ID_YEARLY);
                if (targetProduct == null) targetProduct = productDetailsMap.get(PRODUCT_ID_LIFETIME);
                if (targetProduct == null) targetProduct = productDetailsMap.get(PRODUCT_ID_LIFETIME_LEGACY);
            }

            if (targetProduct != null) {
                BillingFlowParams.ProductDetailsParams.Builder productDetailsParamsBuilder =
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(targetProduct);

                // If subscription, attach selected offer token
                if (targetProduct.getProductType().equals(BillingClient.ProductType.SUBS)) {
                    List<ProductDetails.SubscriptionOfferDetails> offers = targetProduct.getSubscriptionOfferDetails();
                    if (offers != null && !offers.isEmpty()) {
                        productDetailsParamsBuilder.setOfferToken(offers.get(0).getOfferToken());
                    }
                }

                BillingFlowParams billingFlowParams = BillingFlowParams.newBuilder()
                        .setProductDetailsParamsList(Collections.singletonList(productDetailsParamsBuilder.build()))
                        .build();

                billingClient.launchBillingFlow(MainActivity.this, billingFlowParams);
            } else {
                Toast.makeText(MainActivity.this, "Google Play ürün listesi senkronize ediliyor, lütfen tekrar deneyin.", Toast.LENGTH_SHORT).show();
                queryAllVipProducts();
            }
        });
    }

    public void launchVipPurchase() {
        launchVipPurchase("lifetime");
    }

    // ==========================================
    // WebView & JavaScript Bridge Setup
    // ==========================================
    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(false);
        // Pure genuine Chrome Mobile User-Agent to completely eliminate Google/YouTube throttling
        settings.setUserAgentString("Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36");

        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);

        final WebViewAssetLoader assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        webView.addJavascriptInterface(new Object() {

            @JavascriptInterface
            public void buyVipPlan(String plan) {
                MainActivity.this.launchVipPurchase(plan);
            }

            @JavascriptInterface
            public void onFirstClick() {
                handleFirstClickAd();
            }

            @JavascriptInterface
            public void onTrackChanged() {
                triggerTrackChangeAd();
            }

            @JavascriptInterface
            public void playNativeRadio(String url, String name, String genre, String logo) {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_PLAY_RADIO);
                        serviceIntent.putExtra("radio_url", url);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_TITLE, name);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_ARTIST, "🔴 Canlı Yayın • " + genre);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_ART_URL, logo);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startForegroundService(serviceIntent);
                        } else {
                            startService(serviceIntent);
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void toggleNativePlayback() {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_TOGGLE_PLAY);
                        startService(serviceIntent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public boolean isTrackOffline(String trackId) {
                if (trackId == null || trackId.trim().isEmpty()) return false;
                String safeKey = String.valueOf(Math.abs(trackId.trim().hashCode()));
                File localFile = new File(getFilesDir(), "offline_" + safeKey + ".mp3");
                return localFile.exists() && localFile.length() > 30000;
            }

            @JavascriptInterface
            public void stopNativePlayback() {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_STOP);
                        startService(serviceIntent);
                    } catch (Exception ignored) {}
                });
            }

            @JavascriptInterface
            public void closeApp() {
                runOnUiThread(() -> finish());
            }

            @JavascriptInterface
            public void playTrackNative(String idOrUrl, String title, String artist, String artUrl) {
                executor.execute(() -> {
                    try {
                        String streamUrl = null;
                        if (idOrUrl != null && !idOrUrl.trim().isEmpty()) {
                            String safeKey = String.valueOf(Math.abs(idOrUrl.trim().hashCode()));
                            File localFile = new File(getFilesDir(), "offline_" + safeKey + ".mp3");
                            if (localFile.exists() && localFile.length() > 30000) {
                                streamUrl = localFile.getAbsolutePath();
                            }
                        }
                        if (streamUrl == null) {
                            streamUrl = resolveDirectAudioStream(idOrUrl, title, artist);
                        }
                        if (streamUrl != null && !streamUrl.isEmpty()) {
                            final String finalStreamUrl = streamUrl;
                            runOnUiThread(() -> {
                                try {
                                    Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                                    serviceIntent.setAction(MusicPlaybackService.ACTION_PLAY_TRACK);
                                    serviceIntent.putExtra("stream_url", finalStreamUrl);
                                    serviceIntent.putExtra(MusicPlaybackService.EXTRA_TITLE, title);
                                    serviceIntent.putExtra(MusicPlaybackService.EXTRA_ARTIST, artist);
                                    serviceIntent.putExtra(MusicPlaybackService.EXTRA_ART_URL, artUrl);
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        startForegroundService(serviceIntent);
                                    } else {
                                        startService(serviceIntent);
                                    }
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                            });
                        } else {
                            runOnUiThread(() -> {
                                Toast.makeText(MainActivity.this, "Ses akışı alınamadı, internet bağlantınızı kontrol edin.", Toast.LENGTH_SHORT).show();
                            });
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        runOnUiThread(() -> {
                            Toast.makeText(MainActivity.this, "Ses akışı alınamadı.", Toast.LENGTH_SHORT).show();
                        });
                    }
                });
            }

            @JavascriptInterface
            public void saveTrackOffline(String idOrUrl, String title, String artist) {
                if (idOrUrl == null || idOrUrl.trim().isEmpty()) return;
                executor.execute(() -> {
                    try {
                        String cleanId = idOrUrl.trim();
                        if (cleanId.startsWith("content://") || cleanId.startsWith("/")) {
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "✅ Bu parça zaten cihaz hafızanızda!", Toast.LENGTH_SHORT).show());
                            return;
                        }
                        String safeKey = String.valueOf(Math.abs(cleanId.hashCode()));
                        File dest = new File(getFilesDir(), "offline_" + safeKey + ".mp3");
                        if (dest.exists() && dest.length() > 30000) {
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "✅ '" + title + "' zaten çevrimdışı kitaplığınızda kayıtlı!", Toast.LENGTH_SHORT).show());
                            return;
                        }
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "📶 '" + title + "' çevrimdışı dinleme için kaydediliyor...", Toast.LENGTH_SHORT).show());
                        String streamUrl = resolveDirectAudioStream(cleanId, title, artist);
                        if (streamUrl != null && streamUrl.startsWith("http")) {
                            HttpURLConnection conn = (HttpURLConnection) new URL(streamUrl).openConnection();
                            conn.setInstanceFollowRedirects(true);
                            conn.setRequestProperty("User-Agent", "MuzikCepte/2.4");
                            conn.setConnectTimeout(10000);
                            conn.setReadTimeout(20000);
                            conn.connect();
                            int code = conn.getResponseCode();
                            if (code == 200 || code == 206) {
                                try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(dest)) {
                                    byte[] buf = new byte[8192];
                                    int len;
                                    while ((len = in.read(buf)) != -1) {
                                        out.write(buf, 0, len);
                                    }
                                    out.flush();
                                }
                                runOnUiThread(() -> {
                                    Toast.makeText(MainActivity.this, "✅ '" + title + "' başarıyla çevrimdışı kaydedildi!", Toast.LENGTH_LONG).show();
                                    if (webView != null) {
                                        webView.evaluateJavascript("if(window.updateOfflineBadges) window.updateOfflineBadges();", null);
                                    }
                                });
                            }
                            conn.disconnect();
                        } else {
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "Şarkı akışı alınamadı, internetinizi kontrol edin.", Toast.LENGTH_SHORT).show());
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Kaydedilemedi: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                    }
                });
            }

            @JavascriptInterface
            public void getSearchSuggestions(String query) {
                if (query == null || query.trim().isEmpty()) return;
                executor.execute(() -> {
                    try {
                        String encoded = URLEncoder.encode(query.trim(), "UTF-8");
                        String urlStr = "https://suggestqueries.google.com/complete/search?client=firefox&q=" + encoded;
                        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36");
                        conn.setConnectTimeout(4000);
                        conn.setReadTimeout(4000);
                        if (conn.getResponseCode() == 200) {
                            BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                            StringBuilder sb = new StringBuilder();
                            String line;
                            while ((line = reader.readLine()) != null) sb.append(line);
                            reader.close();
                            JSONArray arr = new JSONArray(sb.toString());
                            if (arr.length() > 1) {
                                JSONArray suggestions = arr.getJSONArray(1);
                                runOnUiThread(() -> {
                                    if (webView != null) {
                                        webView.evaluateJavascript("if(window.onSearchSuggestions) window.onSearchSuggestions(" + suggestions.toString() + ");", null);
                                    }
                                });
                            }
                        }
                        conn.disconnect();
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void seekTo(long seconds) {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_SEEK_TO);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_POSITION, seconds * 1000L);
                        startService(serviceIntent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void skipSeconds(long seconds) {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_SKIP_SECONDS);
                        serviceIntent.putExtra("extra_seconds", seconds);
                        startService(serviceIntent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void downloadMusicFileDirect(String ytId, String title, String artist) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Parçayı favorilerinize ekleyerek dilediğiniz zaman dinleyebilirsiniz.", Toast.LENGTH_SHORT).show());
            }

            @JavascriptInterface
            public void showToast(String message) {
                if (message != null && !message.isEmpty()) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show());
                }
            }

            @JavascriptInterface
            public void requestAudioFocus() {
                try {
                    AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) {
                        am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
                    }
                } catch (Exception ignored) {}
            }

            @JavascriptInterface
            public void startBackgroundPlayback(String title, String artist) {
                startBackgroundPlayback(title, artist, true, "", 0, 0);
            }

            @JavascriptInterface
            public void startBackgroundPlayback(String title, String artist, boolean isPlaying) {
                startBackgroundPlayback(title, artist, isPlaying, "", 0, 0);
            }

            @JavascriptInterface
            public void startBackgroundPlayback(String title, String artist, boolean isPlaying, String artUrl, int durationSec, int positionSec) {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_START);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_TITLE, title);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_ARTIST, artist);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_IS_PLAYING, isPlaying);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_ART_URL, artUrl);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_DURATION, (long) durationSec * 1000L);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_POSITION, (long) positionSec * 1000L);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startForegroundService(serviceIntent);
                        } else {
                            startService(serviceIntent);
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void updatePlaybackState(String title, String artist, boolean isPlaying) {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_START);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_TITLE, title);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_ARTIST, artist);
                        serviceIntent.putExtra(MusicPlaybackService.EXTRA_IS_PLAYING, isPlaying);
                        startService(serviceIntent);
                    } catch (Exception ignored) {}
                });
            }

            @JavascriptInterface
            public void stopBackgroundPlayback() {
                runOnUiThread(() -> {
                    try {
                        Intent serviceIntent = new Intent(MainActivity.this, MusicPlaybackService.class);
                        serviceIntent.setAction(MusicPlaybackService.ACTION_STOP);
                        startService(serviceIntent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void showRewardedAd() {
                MainActivity.this.showRewardedAd();
            }

            @JavascriptInterface
            public void launchVipPurchase() {
                MainActivity.this.launchVipPurchase();
            }

            @JavascriptInterface
            public boolean isVipUser() {
                return isVip;
            }

            @JavascriptInterface
            public long getRewardedRemainingSeconds() {
                long left = (rewardedAdFreeUntil - System.currentTimeMillis()) / 1000;
                return Math.max(0, left);
            }


    // ==========================================================
    // %100 YASAL SES MOTORU (ZERO YOUTUBE / ZERO RAPIDAPI)
    // Audius (Tam MP3) + Apple iTunes TR (30 sn & Podcast) +
    // Radio-Browser TR + Cihaz MediaStore MP3
    // ==========================================================
    private String httpGetSimple(String urlStr, int timeoutMs) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "MuzikCepte/2.4.0");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            int code = conn.getResponseCode();
            if (code != 200) {
                conn.disconnect();
                return null;
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            }
            conn.disconnect();
            return sb.toString();
        } catch (Throwable e) {
            return null;
        }
    }

    private String formatSecondsToDuration(int sec) {
        if (sec <= 0) return "03:00";
        int m = sec / 60;
        int s = sec % 60;
        return String.format(java.util.Locale.US, "%02d:%02d", m, s);
    }

    public String resolveDirectAudioStream(String idOrUrl) {
        return resolveDirectAudioStream(idOrUrl, "", "");
    }

    public String resolveDirectAudioStream(String idOrUrl, String title, String artist) {
        if (idOrUrl != null) {
            String trimmed = idOrUrl.trim();
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("content://") || trimmed.startsWith("/")) {
                return trimmed;
            }
            if (trimmed.startsWith("audius:")) {
                return "https://api.audius.co/v1/tracks/" + trimmed.substring(7) + "/stream?app_name=MuzikCepte";
            }
        }
        // Fallback: look up official Apple iTunes TR preview by title + artist
        try {
            String q = ((artist != null ? artist : "") + " " + (title != null ? title : "")).trim();
            if (!q.isEmpty()) {
                String url = "https://itunes.apple.com/search?term=" + URLEncoder.encode(q, "UTF-8") + "&country=tr&media=music&limit=3";
                String body = httpGetSimple(url, 8000);
                if (body != null) {
                    JSONObject root = new JSONObject(body);
                    JSONArray arr = root.optJSONArray("results");
                    if (arr != null && arr.length() > 0) {
                        for (int i = 0; i < arr.length(); i++) {
                            String prev = arr.getJSONObject(i).optString("previewUrl", "");
                            if (!prev.isEmpty()) return prev;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void fetchAudiusTracks(String endpointUrl, JSONArray results, Set<String> seenIds) {
        try {
            String body = httpGetSimple(endpointUrl, 9000);
            if (body == null) return;
            JSONObject root = new JSONObject(body);
            JSONArray data = root.optJSONArray("data");
            if (data == null) return;
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.getJSONObject(i);
                String tid = item.optString("id", "");
                if (tid.isEmpty()) continue;
                String streamUrl = "https://api.audius.co/v1/tracks/" + tid + "/stream?app_name=MuzikCepte";
                if (seenIds.contains(streamUrl)) continue;
                seenIds.add(streamUrl);

                String title = item.optString("title", "Parça");
                JSONObject userObj = item.optJSONObject("user");
                String artist = (userObj != null) ? userObj.optString("name", "Audius Sanatçısı") : "Audius Sanatçısı";
                int dur = item.optInt("duration", 180);
                // Sadece tam uzunluktaki şarkılar (>= 75 sn) alınsın, 20-30 sn kesitler elensin!
                if (dur < 75) continue;
                String art = "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=400";
                JSONObject artObj = item.optJSONObject("artwork");
                if (artObj != null) {
                    String a480 = artObj.optString("480x480", "");
                    String a150 = artObj.optString("150x150", "");
                    if (!a480.isEmpty()) art = a480;
                    else if (!a150.isEmpty()) art = a150;
                }

                JSONObject song = new JSONObject();
                song.put("id", streamUrl);
                song.put("streamUrl", streamUrl);
                song.put("title", title);
                song.put("artist", artist);
                song.put("duration", formatSecondsToDuration(dur));
                song.put("art", art);
                song.put("thumb", art);
                song.put("badge", "🎵 Tam Parça");
                results.put(song);
            }
        } catch (Throwable ignored) {}
    }

    private void fetchItunesTrTracks(String query, int limit, JSONArray results, Set<String> seenIds) {
        try {
            String url = "https://itunes.apple.com/search?term=" + URLEncoder.encode(query, "UTF-8") + "&country=tr&media=music&limit=" + limit;
            String body = httpGetSimple(url, 8000);
            if (body == null) return;
            JSONObject root = new JSONObject(body);
            JSONArray arr = root.optJSONArray("results");
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.getJSONObject(i);
                String prevUrl = item.optString("previewUrl", "");
                if (prevUrl.isEmpty() || seenIds.contains(prevUrl)) continue;
                seenIds.add(prevUrl);

                String title = item.optString("trackName", "");
                String artist = item.optString("artistName", "Sanatçı");
                if (title.isEmpty()) continue;
                String art = item.optString("artworkUrl100", "").replace("100x100bb", "400x400bb");
                if (art.isEmpty()) art = "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=400";

                JSONObject song = new JSONObject();
                song.put("id", prevUrl);
                song.put("streamUrl", prevUrl);
                song.put("title", title);
                song.put("artist", artist);
                song.put("duration", "00:30");
                song.put("art", art);
                song.put("thumb", art);
                song.put("badge", "🎧 Resmi 30 sn");
                results.put(song);
            }
        } catch (Throwable ignored) {}
    }

    private JSONArray parsePodcastRssEpisodes(String feedUrl, String podcastName, String podcastArt) {
        JSONArray episodes = new JSONArray();
        try {
            String xml = httpGetSimple(feedUrl, 9000);
            if (xml == null) return episodes;
            Pattern itemPat = Pattern.compile("<item[^>]*>(.*?)</item>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern titlePat = Pattern.compile("<title[^>]*>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?\\s*</title>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
            Pattern encPat = Pattern.compile("<enclosure[^>]*url=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
            Matcher im = itemPat.matcher(xml);
            int count = 0;
            while (im.find() && count < 15) {
                String block = im.group(1);
                Matcher em = encPat.matcher(block);
                if (!em.find()) continue;
                String audioUrl = em.group(1).replace("&amp;", "&").trim();
                if (!audioUrl.startsWith("http")) continue;
                String epTitle = "Bölüm " + (count + 1);
                Matcher tm = titlePat.matcher(block);
                if (tm.find()) {
                    epTitle = tm.group(1).replaceAll("<[^>]+>", "").trim();
                }
                JSONObject ep = new JSONObject();
                ep.put("id", audioUrl);
                ep.put("streamUrl", audioUrl);
                ep.put("title", epTitle);
                ep.put("artist", podcastName != null ? podcastName : "Türkçe Podcast");
                ep.put("duration", "Podcast");
                ep.put("art", podcastArt != null && !podcastArt.isEmpty() ? podcastArt : "https://images.unsplash.com/photo-1590602847861-f357a9332bbc?w=400");
                ep.put("thumb", ep.getString("art"));
                ep.put("badge", "🎙️ Tam Bölüm");
                episodes.put(ep);
                count++;
            }
        } catch (Throwable ignored) {}
        return episodes;
    }

            @JavascriptInterface
            public void scanDeviceMusic() {
                runOnUiThread(() -> {
                    String perm = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                            ? android.Manifest.permission.READ_MEDIA_AUDIO
                            : android.Manifest.permission.READ_EXTERNAL_STORAGE;
                    if (checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        runDeviceMusicScanAsync();
                    } else {
                        requestPermissions(new String[]{perm}, REQ_AUDIO_SCAN);
                    }
                });
            }

            @JavascriptInterface
            public void fetchLegalCatalog(String mode, String arg1, String arg2) {
                executor.execute(() -> {
                    try {
                        JSONArray out = new JSONArray();
                        Set<String> seen = new HashSet<>();
                        if ("audius_trending".equals(mode)) {
                            fetchAudiusTracks("https://api.audius.co/v1/tracks/trending?limit=35&app_name=MuzikCepte", out, seen);
                        } else if ("audius_genre".equals(mode)) {
                            String g = (arg1 != null && !arg1.isEmpty()) ? arg1 : "Pop";
                            fetchAudiusTracks("https://api.audius.co/v1/tracks/trending?genre=" + URLEncoder.encode(g, "UTF-8") + "&limit=35&app_name=MuzikCepte", out, seen);
                        } else if ("audius_search".equals(mode)) {
                            String q = (arg1 != null && !arg1.isEmpty()) ? arg1 : "turkish";
                            fetchAudiusTracks("https://api.audius.co/v1/tracks/search?query=" + URLEncoder.encode(q, "UTF-8") + "&limit=35&app_name=MuzikCepte", out, seen);
                        } else if ("itunes_tr".equals(mode)) {
                            String q = (arg1 != null && !arg1.isEmpty()) ? arg1 : "Türkçe Pop Hit";
                            fetchItunesTrTracks(q, 22, out, seen);
                        } else if ("podcasts_tr".equals(mode)) {
                            String q = (arg1 != null && !arg1.isEmpty()) ? arg1 : "türkiye";
                            String body = httpGetSimple("https://itunes.apple.com/search?term=" + URLEncoder.encode(q, "UTF-8") + "&country=tr&media=podcast&limit=20", 9000);
                            if (body != null) {
                                JSONArray arr = new JSONObject(body).optJSONArray("results");
                                if (arr != null) {
                                    for (int i = 0; i < arr.length(); i++) {
                                        JSONObject p = arr.getJSONObject(i);
                                        String feed = p.optString("feedUrl", "");
                                        if (feed.isEmpty()) continue;
                                        JSONObject pod = new JSONObject();
                                        pod.put("feedUrl", feed);
                                        pod.put("name", p.optString("collectionName", "Podcast"));
                                        pod.put("artist", p.optString("artistName", "Yayıncı"));
                                        pod.put("genre", p.optString("primaryGenreName", "Podcast"));
                                        pod.put("art", p.optString("artworkUrl600", p.optString("artworkUrl100", "")));
                                        out.put(pod);
                                    }
                                }
                            }
                        } else if ("podcast_episodes".equals(mode)) {
                            out = parsePodcastRssEpisodes(arg1, arg2, "");
                        } else if ("radios_tr".equals(mode)) {
                            String body = httpGetSimple("https://de1.api.radio-browser.info/json/stations/bycountrycodeexact/TR?limit=80&order=clickcount&reverse=true&hidebroken=true", 9000);
                            if (body != null) {
                                JSONArray arr = new JSONArray(body);
                                for (int i = 0; i < arr.length(); i++) {
                                    JSONObject r = arr.getJSONObject(i);
                                    String url = r.optString("url_resolved", r.optString("url", ""));
                                    String name = r.optString("name", "").trim();
                                    if (url.isEmpty() || name.isEmpty() || seen.contains(url)) continue;
                                    seen.add(url);
                                    JSONObject ro = new JSONObject();
                                    ro.put("name", name);
                                    ro.put("url", url);
                                    ro.put("genre", r.optString("tags", "Canlı Radyo").split(",")[0]);
                                    ro.put("logo", r.optString("favicon", "https://images.unsplash.com/photo-1598488035139-bdbb2231ce04?w=150"));
                                    out.put(ro);
                                }
                            }
                        }
                        final String jsonOut = out.toString();
                        final String safeMode = mode.replace("'", "");
                        runOnUiThread(() -> {
                            if (webView != null) {
                                webView.evaluateJavascript("if(window.onLegalCatalogLoaded) window.onLegalCatalogLoaded('" + safeMode + "', " + jsonOut + ");", null);
                            }
                        });
                    } catch (Throwable e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void searchOnlineMusic(String query, int page) {
                executor.execute(() -> {
                    try {
                        JSONArray results = new JSONArray();
                        Set<String> seenIds = new HashSet<>();
                        String cleanQ = (query != null) ? query.trim() : "";
                        if (!cleanQ.isEmpty()) {
                            // 100% Tam Parça Arama (Audius >= 75 sn, 30 sn önizleme YOK!)
                            fetchAudiusTracks("https://api.audius.co/v1/tracks/search?query=" + URLEncoder.encode(cleanQ, "UTF-8") + "&limit=30&app_name=MuzikCepte", results, seenIds);
                        }
                        final String jsonOut = results.toString();
                        runOnUiThread(() -> {
                            if (webView != null) {
                                webView.evaluateJavascript("if(window.onMusicSearchResults) window.onMusicSearchResults(" + jsonOut + ", " + page + ");", null);
                            }
                        });
                    } catch (Exception e) {
                        e.printStackTrace();
                        runOnUiThread(() -> {
                            if (webView != null) {
                                webView.evaluateJavascript("if(window.onMusicSearchError) window.onMusicSearchError('Arama başarısız');", null);
                            }
                        });
                    }
                });
            }

            @JavascriptInterface
            public void searchOnlineMusic(String query) {
                searchOnlineMusic(query, 1);
            }

            @JavascriptInterface
            public void requestDownloadWithReward(String ytId, String title, String artist) {
                downloadMusicFileDirect(ytId, title, artist);
            }

            @JavascriptInterface
            public void downloadMusicFile(String ytId, String title, String artist) {
                downloadMusicFileDirect(ytId, title, artist);
            }

            @JavascriptInterface
            public void downloadMusicFile(String ytId, String title) {
                downloadMusicFileDirect(ytId, title, "");
            }

            @JavascriptInterface
            public void shareMusic(String title, String artist) {
                try {
                    String songInfo = (artist != null && !artist.trim().isEmpty()) ? (artist.trim() + " - " + title.trim()) : title.trim();
                    if (artist != null && title != null && title.trim().toLowerCase().startsWith(artist.trim().toLowerCase())) {
                        songInfo = title.trim();
                    }

                    String shareText = "🎵 " + songInfo + " parçasını MüzikCepte uygulaması ile dinliyorum!\n\nSen de kesintisiz, ücretsiz ve internetsiz dinle:\n📲 Google Play: https://play.google.com/store/apps/details?id=com.muzikcepte.app\n🌐 Hızlı İndir: https://indirimtrendim.com/muzik";
                    
                    try {
                        android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        android.content.ClipData clip = android.content.ClipData.newPlainText("MüzikCepte Link", "https://play.google.com/store/apps/details?id=com.muzikcepte.app");
                        if (clipboard != null) clipboard.setPrimaryClip(clip);
                    } catch (Exception ignored) {}

                    Intent sendIntent = new Intent();
                    sendIntent.setAction(Intent.ACTION_SEND);
                    sendIntent.putExtra(Intent.EXTRA_TEXT, shareText);
                    sendIntent.setType("text/plain");
                    Intent shareIntent = Intent.createChooser(sendIntent, "MüzikCepte ile Paylaş");
                    shareIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(shareIntent);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }

            @JavascriptInterface
            public void shareApp() {
                try {
                    Intent sendIntent = new Intent();
                    sendIntent.setAction(Intent.ACTION_SEND);
                    String shareText = "🎵 MüzikCepte - Kesintisiz Müzik & Canlı Radyo!\n\nMilyonlarca şarkıyı dinle, çevrimdışı kaydet ve canlı radyoların tadını çıkar:\n📲 Google Play: https://play.google.com/store/apps/details?id=com.muzikcepte.app\n🌐 Web: https://indirimtrendim.com/muzik";
                    sendIntent.putExtra(Intent.EXTRA_TEXT, shareText);
                    sendIntent.setType("text/plain");
                    Intent shareIntent = Intent.createChooser(sendIntent, "MüzikCepte'yi Paylaş");
                    shareIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(shareIntent);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }

            @JavascriptInterface
            public void fetchLyrics(String artist, String title) {
                new Thread(() -> {
                    try {
                        String cleanArtist = URLEncoder.encode(artist, "UTF-8");
                        String cleanTitle = URLEncoder.encode(title.replaceAll("\\(.*\\)", "").replaceAll("\\[.*\\]", "").trim(), "UTF-8");
                        URL url = new URL("https://lrclib.net/api/get?artist_name=" + cleanArtist + "&track_name=" + cleanTitle);
                        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                        conn.setRequestMethod("GET");
                        conn.setRequestProperty("User-Agent", "MuzikCepteApp/1.6.0 (https://muzikcepte.app)");
                        conn.setConnectTimeout(5000);
                        conn.setReadTimeout(5000);

                        if (conn.getResponseCode() == 200) {
                            BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                            StringBuilder sb = new StringBuilder();
                            String line;
                            while ((line = in.readLine()) != null) {
                                sb.append(line);
                            }
                            in.close();
                            String jsonStr = sb.toString();
                            runOnUiThread(() -> {
                                webView.evaluateJavascript("if(window.onLyricsLoaded) window.onLyricsLoaded(" + jsonStr + ");", null);
                            });
                        } else {
                            runOnUiThread(() -> {
                                webView.evaluateJavascript("if(window.onLyricsNotFound) window.onLyricsNotFound();", null);
                            });
                        }
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            webView.evaluateJavascript("if(window.onLyricsNotFound) window.onLyricsNotFound();", null);
                        });
                    }
                }).start();
            }

                    @JavascriptInterface
            public void openIndirimTrendim() {
                runOnUiThread(() -> {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.indirimtrendim.app"));
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                    } catch (Exception e) {
                        try {
                            Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.indirimtrendim.app"));
                            webIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(webIntent);
                        } catch (Exception ex) {
                            Toast.makeText(MainActivity.this, "Google Play açılamadı.", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }

            @JavascriptInterface
            public void openIndirimTrendimPlayStore() {
                openIndirimTrendim();
            }

            @JavascriptInterface
            public void setAudioFx(String preset, int bassPercent) {
                try {
                    String safePreset = (preset != null && !preset.trim().isEmpty()) ? preset.trim() : "normal";
                    int safeBass = Math.max(0, Math.min(100, bassPercent));
                    if (prefs != null) {
                        prefs.edit()
                                .putString("eq_preset", safePreset)
                                .putInt("bass_level", safeBass)
                                .apply();
                    }
                    MusicPlaybackService.savedEqPreset = safePreset;
                    MusicPlaybackService.savedBassPercent = safeBass;
                    MusicPlaybackService.applyLiveFxIfRunning();
                } catch (Throwable ignored) {}
            }

            @JavascriptInterface
            public void shareImageWithText(String base64DataUrl, String shareText) {
                executor.execute(() -> {
                    try {
                        if (base64DataUrl == null || base64DataUrl.isEmpty()) return;
                        String pureBase64 = base64DataUrl;
                        int commaIdx = pureBase64.indexOf(',');
                        if (commaIdx >= 0) {
                            pureBase64 = pureBase64.substring(commaIdx + 1);
                        }
                        byte[] imgBytes = Base64.decode(pureBase64, Base64.DEFAULT);
                        File shareDir = new File(getCacheDir(), "share");
                        if (!shareDir.exists()) {
                            shareDir.mkdirs();
                        }
                        File outFile = new File(shareDir, "muzikcepte_dna_card.png");
                        try (FileOutputStream fos = new FileOutputStream(outFile)) {
                            fos.write(imgBytes);
                            fos.flush();
                        }
                        Uri contentUri = FileProvider.getUriForFile(
                                MainActivity.this,
                                getPackageName() + ".fileprovider",
                                outFile
                        );
                        String caption = (shareText != null && !shareText.trim().isEmpty())
                                ? shareText
                                : "Benim Müzik DNA'm! MüzikCepte ile keşfet: https://play.google.com/store/apps/details?id=com.muzikcepte.app";

                        runOnUiThread(() -> {
                            try {
                                Intent sendIntent = new Intent(Intent.ACTION_SEND);
                                sendIntent.setType("image/png");
                                sendIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
                                sendIntent.putExtra(Intent.EXTRA_TEXT, caption);
                                sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                Intent chooser = Intent.createChooser(sendIntent, "Müzik DNA Kartını Paylaş");
                                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(chooser);
                            } catch (Exception e) {
                                Toast.makeText(MainActivity.this, "Paylaşım ekranı açılamadı.", Toast.LENGTH_SHORT).show();
                            }
                        });
                    } catch (Throwable e) {
                        e.printStackTrace();
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Kart paylaşılırken hata oluştu.", Toast.LENGTH_SHORT).show());
                    }
                });
            }

            @JavascriptInterface
            public void grantDailyMissionAdFree(int minutes) {
                runOnUiThread(() -> {
                    try {
                        int safeMin = Math.max(5, Math.min(60, minutes));
                        long targetUntil = System.currentTimeMillis() + (safeMin * 60L * 1000L);
                        if (targetUntil > rewardedAdFreeUntil) {
                            rewardedAdFreeUntil = targetUntil;
                            if (prefs != null) {
                                prefs.edit().putLong("rewarded_until", rewardedAdFreeUntil).apply();
                            }
                        }
                        if (adViewContainer != null) {
                            adViewContainer.setVisibility(View.GONE);
                        }
                        Toast.makeText(MainActivity.this, "🎉 Günlük görevler tamamlandı! " + safeMin + " dakika reklamsız müzik açıldı!", Toast.LENGTH_LONG).show();
                    } catch (Throwable ignored) {}
                });
            }

            @JavascriptInterface
            public void setPlaybackStyle(float speed, float pitch, boolean reverb) {
                try {
                    float safeSpd = Math.max(0.75f, Math.min(1.35f, speed));
                    float safePtc = Math.max(0.75f, Math.min(1.35f, pitch));
                    if (prefs != null) {
                        prefs.edit()
                                .putFloat("playback_speed", safeSpd)
                                .putFloat("playback_pitch", safePtc)
                                .putBoolean("playback_reverb", reverb)
                                .apply();
                    }
                    MusicPlaybackService.savedSpeed = safeSpd;
                    MusicPlaybackService.savedPitch = safePtc;
                    MusicPlaybackService.savedReverb = reverb;
                    MusicPlaybackService.applyLiveFxIfRunning();
                } catch (Throwable ignored) {}
            }

            @JavascriptInterface
            public void setKeepScreenOn(boolean keepOn) {
                runOnUiThread(() -> {
                    try {
                        if (keepOn) {
                            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        } else {
                            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        }
                    } catch (Throwable ignored) {}
                });
            }

            @JavascriptInterface
            public void scheduleMusicAlarm(int hour, int minute, String mode, int radioIdx, String radioUrl, String radioName, String label) {
                runOnUiThread(() -> {
                    try {
                        java.util.Calendar cal = java.util.Calendar.getInstance();
                        cal.set(java.util.Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour)));
                        cal.set(java.util.Calendar.MINUTE, Math.max(0, Math.min(59, minute)));
                        cal.set(java.util.Calendar.SECOND, 0);
                        cal.set(java.util.Calendar.MILLISECOND, 0);
                        if (cal.getTimeInMillis() <= System.currentTimeMillis() + 5000L) {
                            cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
                        }

                        if (prefs != null) {
                            prefs.edit()
                                    .putBoolean("alarm_enabled", true)
                                    .putInt("alarm_hour", hour)
                                    .putInt("alarm_minute", minute)
                                    .putString("alarm_mode", mode != null ? mode : "radio")
                                    .putInt("alarm_radio_idx", radioIdx)
                                    .putString("alarm_radio_url", radioUrl != null ? radioUrl : "")
                                    .putString("alarm_radio_name", radioName != null ? radioName : "Canlı Radyo")
                                    .putString("alarm_label", label != null ? label : "MüzikCepte Alarm")
                                    .apply();
                        }

                        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                        if (am != null) {
                            Intent alarmIntent = new Intent(MainActivity.this, MusicAlarmReceiver.class);
                            PendingIntent pi = PendingIntent.getBroadcast(
                                    MainActivity.this,
                                    202,
                                    alarmIntent,
                                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0)
                            );
                            Intent showIntent = new Intent(MainActivity.this, MainActivity.class);
                            PendingIntent showPi = PendingIntent.getActivity(
                                    MainActivity.this,
                                    203,
                                    showIntent,
                                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0)
                            );
                            AlarmManager.AlarmClockInfo info = new AlarmManager.AlarmClockInfo(cal.getTimeInMillis(), showPi);
                            am.setAlarmClock(info, pi);
                        }
                    } catch (Throwable e) {
                        e.printStackTrace();
                    }
                });
            }

            @JavascriptInterface
            public void cancelMusicAlarm() {
                runOnUiThread(() -> {
                    try {
                        if (prefs != null) {
                            prefs.edit().putBoolean("alarm_enabled", false).apply();
                        }
                        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                        if (am != null) {
                            Intent alarmIntent = new Intent(MainActivity.this, MusicAlarmReceiver.class);
                            PendingIntent pi = PendingIntent.getBroadcast(
                                    MainActivity.this,
                                    202,
                                    alarmIntent,
                                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0)
                            );
                            am.cancel(pi);
                        }
                    } catch (Throwable ignored) {}
                });
            }

            @JavascriptInterface
            public void startVoiceSongFinder() {
                runOnUiThread(() -> {
                    try {
                        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
                        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "🎤 Şarkı adını veya sözlerini söyle...");
                        if (voiceSearchLauncher != null) {
                            voiceSearchLauncher.launch(intent);
                        }
                    } catch (Throwable e) {
                        Toast.makeText(MainActivity.this, "Bu cihazda sesli arama desteklenmiyor.", Toast.LENGTH_SHORT).show();
                    }
                });
            }

        }, "AndroidBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("https://appassets.androidplatform.net/") || url.startsWith("about:blank") || url.startsWith("javascript:")) {
                    return false;
                }
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                    startActivity(intent);
                    return true;
                } catch (Exception e) {
                    return false;
                }
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (progressBar != null) progressBar.setVisibility(View.GONE);
                dispatchPendingAlarmToJs();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar != null) {
                    progressBar.setProgress(newProgress);
                    if (newProgress >= 100) progressBar.setVisibility(View.GONE);
                }
            }
        });
    }
}
