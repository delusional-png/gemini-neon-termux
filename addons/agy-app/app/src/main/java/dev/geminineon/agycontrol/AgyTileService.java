package dev.geminineon.agycontrol;

import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Android Quick Settings tile for 1-tap Pause / Resume of AGY MCP from anywhere.
 */
public final class AgyTileService extends TileService {

    public static void requestSync(Context ctx) {
        try {
            requestListeningState(ctx, new ComponentName(ctx, AgyTileService.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        AgyState st = AgyState.get();
        if ("ONLINE".equals(st.state)) {
            TermuxBridge.runMcpAction(this, "pause");
        } else {
            TermuxBridge.runMcpAction(this, "resume");
        }
        AgyControlService.ensureStarted(this);
        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        AgyState st = AgyState.get();
        tile.setLabel("AGY MCP");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setSubtitle(st.state);
        }
        tile.setState("ONLINE".equals(st.state) ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
