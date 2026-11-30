package app.browzomje.extension.pinterest;

import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;

import java.io.File;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Board downloads use every native API page on supported paging targets.
 * Older targets retain the loaded-Pins fallback. Transfers and terminal batch
 * accounting run independently of the menu and preserve their selected directory.
 */
final class BoardDownloadHandler {

    /** `boards/<id>/pins/`, con o senza prefisso di versione dell'API. */
    private static final Pattern BOARD_FEED_URL = Pattern.compile("boards/([^/]+)/pins");

    /**
     * Quante bacheche tenere in memoria contemporaneamente.
     *
     * <p>Va tenuto alto perché una singola risposta del feed principale porta pin di decine di
     * bacheche diverse, e ognuna entra in questa mappa. Con un limite basso bastava una
     * schermata di feed per sfrattare la bacheca aperta mentre {@link #currentBoardId}
     * continuava a puntarci, e il download non trovava più nulla da scaricare. L'accorgimento
     * decisivo è però che la bacheca corrente non viene mai sfrattata, vedi {@link #store}.
     */
    private static final int MAX_BOARDS = 64;

    /** boardId -> (pinId -> pin catturato), in ordine di comparsa. */
    private static final LinkedHashMap<String, LinkedHashMap<String, CapturedPin>> BOARDS =
            new LinkedHashMap<>();

    /** Ultima bacheca di cui è arrivata una risposta: è quella che l'utente sta guardando. */
    private static volatile String currentBoardId;

    private BoardDownloadHandler() {}

    /** Un pin ridotto a ciò che serve per scaricarlo. */
    private static final class CapturedPin {
        String id;
        String boardId;
        String boardName;
        String imageUrl;
        int imageWidth, imageHeight;
        String videoUrl;      // MP4 diretto, scaricabile
        boolean videoOnlyStreaming; // video presente ma solo HLS/DASH
    }

    // ------------------------------------------------------------------ cattura

    /**
     * Chiamata dall'hook sulle risposte del feed: memorizza i pin raggruppandoli per bacheca
     * di appartenenza.
     *
     * <h3>Come si capisce qual è la bacheca aperta</h3>
     * Due segnali, perché nessuno dei due è garantito da solo:
     *
     * <ol>
     *   <li><b>URL della risposta</b> ({@code boards/<id>/pins/}): è la prova certa che questa
     *       risposta arriva da una bacheca. Non tutti i tipi di risposta però portano l'URL.</li>
     *   <li><b>Provenienza dei pin</b>: ogni pin dichiara la bacheca in cui è salvato. Se
     *       praticamente tutti i pin di una risposta appartengono alla stessa bacheca, quella
     *       è la bacheca aperta — sul feed principale i pin arrivano invece da bacheche diverse.</li>
     * </ol>
     *
     * I pin vengono comunque raggruppati per bacheca: anche se nessuno dei due segnali
     * identifica la schermata corrente, i dati sono già lì.
     */
    static void captureFeed(Object feedPage) {
        try {
            List<?> items = firstNonEmptyList(feedPage);
            if (items == null || items.isEmpty()) {
                return;
            }

            String urlBoardId = boardIdOf(feedPage);
            Map<String, Integer> perBoard = new LinkedHashMap<>();
            int captured = 0;

            for (Object item : items) {
                CapturedPin pin = capture(item);
                if (pin == null || pin.boardId == null) {
                    continue;
                }
                captured++;
                Integer previous = perBoard.get(pin.boardId);
                perBoard.put(pin.boardId, previous == null ? 1 : previous + 1);
                store(pin);
            }

            if (captured == 0) {
                return;
            }

            String detected = urlBoardId != null ? urlBoardId : dominantBoard(perBoard, captured);
            if (detected != null) {
                currentBoardId = detected;
                int total;
                synchronized (BOARDS) {
                    LinkedHashMap<String, CapturedPin> board = BOARDS.get(detected);
                    total = board == null ? 0 : board.size();
                }
                MorpheLog.i(MorpheLog.BOARD, "current board " + detected + " (detected from "
                        + (urlBoardId != null ? "URL" : "where the pins come from") + "): "
                        + total + " pins in memory");
            } else {
                MorpheLog.d(MorpheLog.BOARD, "response spans " + perBoard.size()
                        + " different boards: this is not a board screen");
            }
        } catch (Throwable t) {
            MorpheLog.e(MorpheLog.BOARD, "could not capture the pins of the board", t);
        }
    }

    /**
     * @return la bacheca a cui appartiene la quasi totalità dei pin della risposta, o null se
     *     provengono da bacheche diverse (tipico del feed principale e della ricerca).
     *
     * <p>Una risposta i cui pin vengono <em>tutti</em> dalla stessa bacheca viene accettata a
     * prescindere da quanti sono: le bacheche piccole esistono, e una soglia minima di pin le
     * escludeva (una bacheca da 3 pin non veniva mai riconosciuta). Il rischio di un falso
     * positivo sul feed principale è ininfluente: la voce di download compare solo quando il
     * menu dichiara di essere stato aperto da una bacheca, non in base a questo valore.
     */
    private static String dominantBoard(Map<String, Integer> perBoard, int total) {
        if (perBoard.size() == 1) {
            return perBoard.keySet().iterator().next();
        }
        for (Map.Entry<String, Integer> entry : perBoard.entrySet()) {
            if (entry.getValue() * 10 >= total * 9) { // >= 90%
                return entry.getKey();
            }
        }
        return null;
    }

    private static void store(CapturedPin pin) {
        LinkedHashMap<String, CapturedPin> board;
        synchronized (BOARDS) {
            board = BOARDS.get(pin.boardId);
            if (board == null) {
                board = new LinkedHashMap<>();
                BOARDS.put(pin.boardId, board);
                evictOldest();
            }
        }
        synchronized (board) {
            board.put(pin.id, pin);
        }
    }

    /** Fa spazio togliendo le bacheche più vecchie, saltando quella corrente. */
    private static void evictOldest() {
        String protectedBoard = currentBoardId;
        java.util.Iterator<String> iterator = BOARDS.keySet().iterator();
        while (BOARDS.size() > MAX_BOARDS && iterator.hasNext()) {
            String candidate = iterator.next();
            if (candidate.equals(protectedBoard)) {
                continue;
            }
            iterator.remove();
        }
    }

    /** @return l'id della bacheca se questa risposta arriva da `boards/<id>/pins/`. */
    private static String boardIdOf(Object feedPage) throws IllegalAccessException {
        Class<?> clazz = feedPage.getClass();
        while (clazz != null && !clazz.getName().startsWith("java.")) {
            for (java.lang.reflect.Field field : clazz.getDeclaredFields()) {
                if (field.getType() != String.class) {
                    continue;
                }
                field.setAccessible(true);
                Object value = field.get(feedPage);
                if (!(value instanceof String)) {
                    continue;
                }
                Matcher matcher = BOARD_FEED_URL.matcher((String) value);
                if (matcher.find()) {
                    return matcher.group(1);
                }
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    private static List<?> firstNonEmptyList(Object feedPage) throws IllegalAccessException {
        Class<?> clazz = feedPage.getClass();
        while (clazz != null && !clazz.getName().startsWith("java.")) {
            for (java.lang.reflect.Field field : clazz.getDeclaredFields()) {
                if (!List.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                field.setAccessible(true);
                Object value = field.get(feedPage);
                if (value instanceof List && !((List<?>) value).isEmpty()) {
                    return (List<?>) value;
                }
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    /** @return il pin ridotto all'essenziale, o null se l'oggetto non è un pin scaricabile. */
    private static CapturedPin capture(Object item) {
        if (item == null) {
            return null;
        }
        Object id = AdDetector.fieldValueBySerializedName(item, "id");
        if (!(id instanceof String) || ((String) id).isEmpty()) {
            return null;
        }

        CapturedPin pin = new CapturedPin();
        pin.id = (String) id;
        pin.imageUrl = bestImageUrl(item);
        Object image = PinImageMenu.bestImage(item);
        Object width = AdDetector.fieldValueBySerializedName(image, "width");
        Object height = AdDetector.fieldValueBySerializedName(image, "height");
        pin.imageWidth = width instanceof Number ? ((Number) width).intValue() : 0;
        pin.imageHeight = height instanceof Number ? ((Number) height).intValue() : 0;

        // Ogni pin dichiara la bacheca in cui è salvato: è così che i pin vengono raggruppati,
        // senza dover dipendere dall'URL della richiesta.
        Object board = AdDetector.fieldValueBySerializedName(item, "board");
        if (board != null) {
            Object boardId = AdDetector.fieldValueBySerializedName(board, "id");
            Object boardName = AdDetector.fieldValueBySerializedName(board, "name");
            pin.boardId = boardId instanceof String ? (String) boardId : null;
            pin.boardName = boardName instanceof String ? (String) boardName : null;
        }

        Map<?, ?> tracks = PinterestReflection.findVideoTracks(item);
        if (tracks != null && !tracks.isEmpty()) {
            pin.videoUrl = VideoDownloadHandler.bestMp4Url(tracks);
            pin.videoOnlyStreaming = pin.videoUrl == null;
        }

        if (pin.imageUrl == null && pin.videoUrl == null && !pin.videoOnlyStreaming) {
            return null;
        }
        return pin;
    }

    /**
     * @return l'URL dell'immagine alla risoluzione più alta disponibile.
     *
     * <p>Il campo `images` del Pin è una mappa "dimensione -> oggetto immagine" (`236x`,
     * `474x`, `736x`, `orig`…). Si sceglie per larghezza dichiarata, non per nome della chiave:
     * i nomi cambiano, il campo `width` no.
     */
    private static String bestImageUrl(Object pin) {
        Object image = PinImageMenu.bestImage(pin);
        Object url = image == null ? null : AdDetector.fieldValueBySerializedName(image, "url");
        return url instanceof String ? (String) url : null;
    }

    // ------------------------------------------------------------------ superficie corrente

    /**
     * @return true se il menu contestuale aperto appartiene a una bacheca.
     *
     * <p>Il menu del pin porta con sé un enum che dice da quale schermata è stato aperto
     * (HOMEFEED, SEARCH, BOARD, BOARD_SECTION…). I nomi delle costanti sopravvivono
     * all'offuscamento, quindi si cercano quelli invece del nome della classe.
     */
    static boolean isBoardSurface(Object menuContainer) {
        if (menuContainer == null) {
            return false;
        }
        try {
            Class<?> clazz = menuContainer.getClass();
            while (clazz != null && !clazz.getName().startsWith("android.")) {
                for (java.lang.reflect.Field field : clazz.getDeclaredFields()) {
                    if (!field.getType().isEnum()) {
                        continue;
                    }
                    Object[] constants = field.getType().getEnumConstants();
                    if (!looksLikeSurfaceEnum(constants)) {
                        continue;
                    }
                    field.setAccessible(true);
                    Object value = field.get(menuContainer);
                    if (!(value instanceof Enum)) {
                        continue;
                    }
                    String name = ((Enum<?>) value).name();
                    MorpheLog.d(MorpheLog.BOARD, "menu opened from surface " + name);
                    return name.startsWith("BOARD");
                }
                clazz = clazz.getSuperclass();
            }
        } catch (Throwable t) {
            MorpheLog.w(MorpheLog.BOARD, "could not determine which surface the menu belongs to", t);
        }
        return false;
    }

    private static boolean looksLikeSurfaceEnum(Object[] constants) {
        if (constants == null || constants.length < 5) {
            return false;
        }
        boolean hasHomefeed = false;
        boolean hasBoard = false;
        for (Object constant : constants) {
            String name = ((Enum<?>) constant).name();
            hasHomefeed |= "HOMEFEED".equals(name);
            hasBoard |= "BOARD".equals(name);
        }
        return hasHomefeed && hasBoard;
    }

    /** @return quanti pin della bacheca corrente sono in memoria (0 se nessuna). */
    static int currentBoardPinCount() {
        String boardId = currentBoardId;
        if (boardId == null) {
            return 0;
        }
        synchronized (BOARDS) {
            LinkedHashMap<String, CapturedPin> board = BOARDS.get(boardId);
            return board == null ? 0 : board.size();
        }
    }

    // ------------------------------------------------------------------ download

    /** Avvia il download di tutti i pin catturati per la bacheca corrente. */
    static void downloadCurrentBoard(final Context context) {
        downloadBoard(context, currentBoardId);
    }

    static void downloadBoard(final Context context, final String boardId) {
        if(boardId==null){PinterestUtils.showNativeToast(context,PinterestUtils.getString("download_failed"));return;}
        try{BoardDownloadQueue.enqueue(context,boardId);}
        catch(Exception failure){MorpheLog.w(MorpheLog.BOARD,"cannot queue board",failure);PinterestUtils.showNativeToast(context,PinterestUtils.getString("download_failed"));}
    }

    /** Called only for the FIFO head. No queued board performs API or media I/O. */
    static void prepareQueuedBoard(Context context, org.json.JSONObject job) throws Exception {
        String boardId=job.getString("board");
        final List<CapturedPin> pins=new ArrayList<>();
        if(NativeBoardPager.enabled()){
            for(Object model:NativeBoardPager.all(boardId)){
                CapturedPin pin=capture(model);if(pin!=null){pin.boardId=boardId;pins.add(pin);}
            }
        }else synchronized(BOARDS){Map<String,CapturedPin> cached=BOARDS.get(boardId);if(cached!=null)pins.addAll(cached.values());}
        if(pins.isEmpty())throw new IllegalStateException("Board has no downloadable Pins");
        String name=null;for(CapturedPin pin:pins)if(pin.boardName!=null&&!pin.boardName.isEmpty()){name=pin.boardName;break;}
        String folder=safe(name==null?boardId:name);org.json.JSONArray media=new org.json.JSONArray();int skipped=0;
        for(CapturedPin pin:pins){
            String url=pin.videoUrl!=null?pin.videoUrl:pin.imageUrl;
            if((pin.videoOnlyStreaming&&pin.videoUrl==null)||url==null){skipped++;continue;}
            media.put(new org.json.JSONObject().put("id",pin.id).put("source",url).put("width",pin.imageWidth)
                    .put("height",pin.imageHeight).put("video",pin.videoUrl!=null));
        }
        BoardDownloadQueue.prepared(context,job,folder,media,skipped);
    }

    /**
     * Scarica l'immagine di un singolo pin, per il tasto del menu circolare.
     *
     * <p>Riusa la stessa scelta della risoluzione e la stessa cartella del download di una bacheca,
     * così un pin salvato da qui finisce dove l'utente si aspetta di trovarlo.
     */
    static void downloadSinglePin(Context context, Object pin) {
        if (context == null || pin == null) {
            return;
        }
        try {
            String url = bestImageUrl(pin);
            if (url == null || url.isEmpty()) {
                MorpheLog.w(MorpheLog.BOARD, "pin without a usable image: nothing to download");
                PinterestUtils.showNativeToast(context, PinterestUtils.getString("no_image"));
                return;
            }
            Object id = AdDetector.fieldValueBySerializedName(pin, "id");
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                Object image = PinImageMenu.bestImage(pin);
                Object width = AdDetector.fieldValueBySerializedName(image, "width");
                Object height = AdDetector.fieldValueBySerializedName(image, "height");
                PinImageDownloader.download(context, id instanceof String ? (String) id : null, url,
                        width instanceof Number ? ((Number) width).intValue() : 0,
                        height instanceof Number ? ((Number) height).intValue() : 0);
                return;
            }
            String name = (id instanceof String ? (String) id : "pin") + extensionOf(url);

            DownloadManager manager =
                    (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (manager == null) {
                return;
            }
            enqueue(manager, url, "Pins", name, DownloadLocation.imageDirectory());
            MorpheLog.ok(MorpheLog.BOARD, "single Pin download queued");
            PinterestUtils.showNativeToast(context,
                    PinterestUtils.getString("download_image_started"));
        } catch (Throwable t) {
            MorpheLog.e(MorpheLog.BOARD, "could not download the pin", t);
            PinterestUtils.showNativeToast(context, PinterestUtils.getString("download_failed"));
        }
    }

    private static long enqueue(DownloadManager manager, String url, String folder, String name, String directory) {
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
        request.setTitle(name);
        request.setDescription("Pinterest — " + folder);
        String extension = extensionOf(name).substring(1).toLowerCase(java.util.Locale.ROOT);
        String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        if (mime != null) request.setMimeType(mime);

        // VISIBILE SOLO DURANTE il download, non a fine download: scaricando una bacheca
        // intera si parla di centinaia di file, e una notifica di completamento per ciascuno
        // sommergerebbe la tendina.
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);

        // Una sottocartella per bacheca, così i file non si mescolano fra loro né con il
        // resto dei download.
        request.setDestinationInExternalPublicDir(
                DownloadLocation.publicRoot(directory), DownloadLocation.relativePath(directory) + "/" + safe(name));
        return manager.enqueue(request);
    }

    private static String extensionOf(String url) {
        String path = url.contains("?") ? url.substring(0, url.indexOf('?')) : url;
        int dot = path.lastIndexOf('.');
        int slash = path.lastIndexOf('/');
        if (dot > slash && dot < path.length() - 1 && path.length() - dot <= 6) {
            return path.substring(dot);
        }
        return ".jpg";
    }

    private static String safe(String name) {
        return name.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /**
     * @return true se questo pin è già stato scaricato in una sessione precedente.
     *
     * <p>Senza questo controllo, ri-scaricare una bacheca non salta niente: {@code DownloadManager}
     * non sovrascrive e non salta, <b>rinomina</b>. Alla seconda passata si ritrovano
     * {@code <id>-1.jpg}, alla terza {@code <id>-2.jpg}, e la cartella si riempie di copie dello
     * stesso pin — è il motivo per cui una bacheca da 28 pin poteva produrre 46 file.
     *
     * <p>Il nome del file è l'id del pin, che è stabile: la presenza del file è quindi una risposta
     * esatta alla domanda "questo pin ce l'ho già", non un'euristica.
     */
    private static boolean alreadyDownloaded(String directory, String name) {
        try {
            File destination = new File(
                    DownloadLocation.directory(directory), safe(name));
            return destination.exists();
        } catch (Throwable t) {
            // Non potendo controllare, si scarica: un doppione è meno grave di un pin mancante.
            MorpheLog.d(MorpheLog.BOARD, "could not check whether " + name + " already exists: " + t);
            return false;
        }
    }

    private static String buildSummary(
            int images, int videos, int streamingSkipped, int alreadyThere, int failed) {
        StringBuilder sb = new StringBuilder();
        sb.append(PinterestUtils.getString("board_download_done")
                .replace("%1", MorpheStrings.number(images))
                .replace("%2", MorpheStrings.number(videos)));
        if (alreadyThere > 0) {
            sb.append(' ').append(PinterestUtils.getString("board_download_already")
                    .replace("%d", MorpheStrings.number(alreadyThere)));
        }
        if (streamingSkipped > 0) {
            sb.append(' ').append(PinterestUtils.getString("board_download_skipped")
                    .replace("%d", MorpheStrings.number(streamingSkipped)));
        }
        if (failed > 0) {
            sb.append(' ').append(PinterestUtils.getString("board_download_failed")
                    .replace("%d", MorpheStrings.number(failed)));
        }
        return sb.toString();
    }

    /** Solo per diagnostica. */
    static String describe() {
        synchronized (BOARDS) {
            if (BOARDS.isEmpty()) {
                return "no board visited";
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, LinkedHashMap<String, CapturedPin>> entry : BOARDS.entrySet()) {
                sb.append(entry.getKey()).append('=').append(entry.getValue().size()).append(" pins; ");
            }
            return sb.toString().trim();
        }
    }
}
