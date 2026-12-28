package io.github.some_example_name;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Animation;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.objects.TiledMapTileMapObject;
import com.badlogic.gdx.maps.tiled.renderers.OrthogonalTiledMapRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Array;

import java.util.Comparator;

public class TestMapScreen extends ScreenAdapter {
    private static final String MAP_PATH = "txt de tiles/mapaProyecto.tmx";
    private static final String ASTRONAUT_TEXTURE_PATH = "txt de tiles/astronauta.png";

    private static final float PLAYER_SPEED = 8f;
    private static final float PLAYER_SIZE = 1f;
    private static final float PLAYER_DRAW_SCALE = 1.6f;
    private static final float CAMERA_ZOOM = 0.85f;

    // Coordenadas de referencia tomadas de Tiled (en pixeles)
    private static final float SPAWN_PX_X = 96f;
    private static final float SPAWN_PX_Y = 416f;

    // Limite angosto de la capa "1"
    private static final float HITBOX_WIDTH = 0.55f;
    private static final float HITBOX_HEIGHT = 0.45f;
    private static final float HITBOX_OFFSET_X = (PLAYER_SIZE - HITBOX_WIDTH) * 0.5f;
    private static final float HITBOX_OFFSET_Y = 0.08f;
    private static final float PATH_MARGIN = 0.22f;

    private static final String PATH_LAYER_NAME = "1";
    private static final String OBJECTS_LAYER_NAME = "Capa de Objetos 1";

    // Capas que se dibujan ENCIMA del jugador para que pase por debajo
    private static final String[] FOREGROUND_TILE_LAYERS = {
        "arboles1cap7",
        "hongoscap9",
        "hongos capa9"
    };

    private static final Comparator<WorldObject> WORLD_OBJECT_SORTER =
        (a, b) -> Float.compare(b.baseCollider.y, a.baseCollider.y);

    private enum Direction { DOWN, UP, LEFT, RIGHT }

    private static class WorldObject {
        final Rectangle bounds;
        final Rectangle baseCollider;
        final TextureRegion region;

        WorldObject(Rectangle bounds, TextureRegion region) {
            this.bounds = bounds;
            this.region = region;
            float baseH = Math.min(bounds.height, Math.max(0.35f, bounds.height * 0.45f));
            this.baseCollider = new Rectangle(bounds.x, bounds.y, bounds.width, baseH);
        }
    }

    private final Main game;
    private final Rectangle tempHitbox = new Rectangle();

    private TiledMap map;
    private TiledMapTileLayer pathLayer;
    private OrthogonalTiledMapRenderer mapRenderer;
    private ShapeRenderer shapeRenderer;

    private Texture spriteSheet;
    private Animation<TextureRegion> idleAnim;
    private Animation<TextureRegion> walkDownAnim;
    private Animation<TextureRegion> walkLeftAnim;
    private Animation<TextureRegion> walkRightAnim;
    private Animation<TextureRegion> walkUpAnim;
    private Direction facing = Direction.DOWN;
    private float animStateTime = 0f;
    private boolean isMoving = false;

    private final Array<TiledMapTileLayer> groundLayers = new Array<>();
    private final Array<TiledMapTileLayer> foregroundLayers = new Array<>();
    private final Array<WorldObject> worldObjects = new Array<>();

    private float unitScaleX = 1f / 16f;
    private float unitScaleY = 1f / 16f;
    private float playerX;
    private float playerY;
    private float mapWidthWorld;
    private float mapHeightWorld;
    private float previousZoom = 1f;

    public TestMapScreen(Main game) {
        this.game = game;
    }

    @Override
    public void show() {
        AssetService assetService = game.getAssetService();
        map = assetService.loadMap(MAP_PATH);
        shapeRenderer = new ShapeRenderer();
        initAstronautAnimations();

        MapProperties props = map.getProperties();
        int tileWidth = props.get("tilewidth", 16, Integer.class);
        int tileHeight = props.get("tileheight", 16, Integer.class);
        int mapWidthTiles = props.get("width", 0, Integer.class);
        int mapHeightTiles = props.get("height", 0, Integer.class);

        unitScaleX = 1f / tileWidth;
        unitScaleY = 1f / tileHeight;
        mapRenderer = new OrthogonalTiledMapRenderer(map, unitScaleX, game.getBatch());

        mapWidthWorld = mapWidthTiles * tileWidth * unitScaleX;
        mapHeightWorld = mapHeightTiles * tileHeight * unitScaleY;

        MapLayer layer = map.getLayers().get(PATH_LAYER_NAME);
        if (layer instanceof TiledMapTileLayer) {
            pathLayer = (TiledMapTileLayer) layer;
        } else {
            Gdx.app.error("TestMapScreen", "No se encontro la capa de tiles '" + PATH_LAYER_NAME + "'.");
        }

        classifyTileLayers();
        loadWorldObjects(map.getLayers().get(OBJECTS_LAYER_NAME));
        initSpawnPosition();

        OrthographicCamera camera = game.getCamera();
        previousZoom = camera.zoom;
        camera.zoom = CAMERA_ZOOM;
        updateCamera();
    }

    private void initAstronautAnimations() {
        spriteSheet = game.getAssetService().loadTexture(ASTRONAUT_TEXTURE_PATH);

        int cols = 4;
        int rows = 4;
        int cellW = spriteSheet.getWidth() / cols;
        int cellH = spriteSheet.getHeight() / rows;

        walkDownAnim  = createRowAnimation(0, cols, cellW, cellH, 1f / 8f);
        walkLeftAnim  = createRowAnimation(1, cols, cellW, cellH, 1f / 8f);
        walkRightAnim = createRowAnimation(2, cols, cellW, cellH, 1f / 8f);
        walkUpAnim    = createRowAnimation(3, cols, cellW, cellH, 1f / 8f);

        Array<TextureRegion> idleFrames = new Array<>(cols);
        for (int c = 0; c < cols; c++) {
            idleFrames.add(new TextureRegion(spriteSheet, c * cellW, 0, cellW, cellH));
        }
        idleAnim = new Animation<>(1f / 6f, idleFrames, Animation.PlayMode.LOOP);
    }

    private Animation<TextureRegion> createRowAnimation(int row, int cols, int cellW, int cellH, float frameDuration) {
        Array<TextureRegion> frames = new Array<>(cols);
        int y = row * cellH;
        for (int c = 0; c < cols; c++) {
            frames.add(new TextureRegion(spriteSheet, c * cellW, y, cellW, cellH));
        }
        return new Animation<>(frameDuration, frames, Animation.PlayMode.LOOP);
    }

    private void classifyTileLayers() {
        groundLayers.clear();
        foregroundLayers.clear();

        for (MapLayer layer : map.getLayers()) {
            if (!(layer instanceof TiledMapTileLayer)) {
                continue;
            }
            TiledMapTileLayer tileLayer = (TiledMapTileLayer) layer;
            if (isForegroundLayer(tileLayer.getName())) {
                foregroundLayers.add(tileLayer);
            } else {
                groundLayers.add(tileLayer);
            }
        }
    }

    private boolean isForegroundLayer(String name) {
        for (String fg : FOREGROUND_TILE_LAYERS) {
            if (fg.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private void loadWorldObjects(MapLayer objectsLayer) {
        worldObjects.clear();
        if (objectsLayer == null) {
            Gdx.app.log("TestMapScreen", "No se encontro la capa de objetos '" + OBJECTS_LAYER_NAME + "'.");
            return;
        }

        for (MapObject obj : objectsLayer.getObjects()) {
            if (obj instanceof TiledMapTileMapObject) {
                TiledMapTileMapObject tileObj = (TiledMapTileMapObject) obj;
                TextureRegion region = tileObj.getTextureRegion();
                float x = tileObj.getX() * unitScaleX;
                float y = tileObj.getY() * unitScaleY;
                float w = region != null ? region.getRegionWidth() * tileObj.getScaleX() * unitScaleX : 1f;
                float h = region != null ? region.getRegionHeight() * tileObj.getScaleY() * unitScaleY : 1f;
                worldObjects.add(new WorldObject(new Rectangle(x, y, w, h), region));
            } else if (obj instanceof RectangleMapObject) {
                Rectangle r = ((RectangleMapObject) obj).getRectangle();
                Rectangle bounds = new Rectangle(
                    r.x * unitScaleX,
                    r.y * unitScaleY,
                    r.width * unitScaleX,
                    r.height * unitScaleY
                );
                worldObjects.add(new WorldObject(bounds, null));
            }
        }
    }

    private void initSpawnPosition() {
        float worldX = SPAWN_PX_X * unitScaleX;
        float worldYBottomUp = SPAWN_PX_Y * unitScaleY;
        float worldYTopDown = Math.max(0f, mapHeightWorld - (SPAWN_PX_Y * unitScaleY));

        if (isOnPath(worldX + PLAYER_SIZE * 0.5f, worldYBottomUp + PLAYER_SIZE * 0.5f)) {
            playerX = worldX;
            playerY = worldYBottomUp;
            return;
        }

        if (isOnPath(worldX + PLAYER_SIZE * 0.5f, worldYTopDown + PLAYER_SIZE * 0.5f)) {
            playerX = worldX;
            playerY = worldYTopDown;
            return;
        }

        if (!findNearestPathSpawn(worldX, worldYBottomUp)) {
            playerX = worldX;
            playerY = worldYBottomUp;
        }
        clampPlayerToMap();
    }

    private boolean findNearestPathSpawn(float targetX, float targetY) {
        if (pathLayer == null) {
            return false;
        }

        boolean found = false;
        float bestDistSq = Float.MAX_VALUE;
        int bestX = 0;
        int bestY = 0;

        for (int y = 0; y < pathLayer.getHeight(); y++) {
            for (int x = 0; x < pathLayer.getWidth(); x++) {
                TiledMapTileLayer.Cell cell = pathLayer.getCell(x, y);
                if (cell != null && cell.getTile() != null) {
                    float dx = (x + 0.5f) - targetX;
                    float dy = (y + 0.5f) - targetY;
                    float distSq = dx * dx + dy * dy;
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        bestX = x;
                        bestY = y;
                        found = true;
                    }
                }
            }
        }

        if (found) {
            playerX = bestX + (1f - PLAYER_SIZE) * 0.5f;
            playerY = bestY + (1f - PLAYER_SIZE) * 0.5f;
        }
        return found;
    }

    @Override
    public void render(float delta) {
        updatePlayer(delta);
        updateCamera();

        OrthographicCamera camera = game.getCamera();
        mapRenderer.setView(camera);

        // 1. Capas de suelo / camino / base
        mapRenderer.getBatch().begin();
        for (TiledMapTileLayer layer : groundLayers) {
            mapRenderer.renderTileLayer(layer);
        }
        mapRenderer.getBatch().end();

        // 2. Objetos + jugador ordenados por Y
        renderObjectsAndPlayer(camera);

        // 3. Capas altas (arboles1cap7, hongoscap9, hongos capa9)
        mapRenderer.getBatch().begin();
        for (TiledMapTileLayer layer : foregroundLayers) {
            mapRenderer.renderTileLayer(layer);
        }
        mapRenderer.getBatch().end();
    }

    private void renderObjectsAndPlayer(OrthographicCamera camera) {
        worldObjects.sort(WORLD_OBJECT_SORTER);

        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(camera.combined);

        boolean playerDrawn = false;
        float playerSortY = playerY;

        batch.begin();
        for (WorldObject obj : worldObjects) {
            if (!playerDrawn && playerSortY >= obj.baseCollider.y) {
                drawPlayer(camera, batch);
                playerDrawn = true;
            }
            if (obj.region != null) {
                batch.draw(obj.region, obj.bounds.x, obj.bounds.y, obj.bounds.width, obj.bounds.height);
            }
        }
        if (!playerDrawn) {
            drawPlayer(camera, batch);
        }
        batch.end();
    }

    private void drawPlayer(OrthographicCamera camera, SpriteBatch batch) {
        Animation<TextureRegion> activeWalk;
        switch (facing) {
            case UP:
                activeWalk = walkUpAnim;
                break;
            case LEFT:
                activeWalk = walkLeftAnim;
                break;
            case RIGHT:
                activeWalk = walkRightAnim;
                break;
            case DOWN:
            default:
                activeWalk = walkDownAnim;
                break;
        }

        if (activeWalk != null && idleAnim != null) {
            TextureRegion frame = isMoving
                ? activeWalk.getKeyFrame(animStateTime, true)
                : idleAnim.getKeyFrame(0f);

            float drawW = PLAYER_SIZE * PLAYER_DRAW_SCALE;
            float drawH = drawW * (frame.getRegionHeight() / (float) frame.getRegionWidth());
            float drawX = playerX - (drawW - PLAYER_SIZE) * 0.5f;
            batch.draw(frame, drawX, playerY, drawW, drawH);
            return;
        }

        batch.end();
        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(Color.RED);
        shapeRenderer.rect(playerX, playerY, PLAYER_SIZE, PLAYER_SIZE);
        shapeRenderer.end();
        batch.begin();
    }

    private void updatePlayer(float delta) {
        float dx = 0f;
        float dy = 0f;

        if (Gdx.input.isKeyPressed(Input.Keys.A) || Gdx.input.isKeyPressed(Input.Keys.LEFT)) {
            dx -= 1f;
        }
        if (Gdx.input.isKeyPressed(Input.Keys.D) || Gdx.input.isKeyPressed(Input.Keys.RIGHT)) {
            dx += 1f;
        }
        if (Gdx.input.isKeyPressed(Input.Keys.W) || Gdx.input.isKeyPressed(Input.Keys.UP)) {
            dy += 1f;
        }
        if (Gdx.input.isKeyPressed(Input.Keys.S) || Gdx.input.isKeyPressed(Input.Keys.DOWN)) {
            dy -= 1f;
        }

        if (dx != 0f && dy != 0f) {
            float invSqrt2 = 0.70710677f;
            dx *= invSqrt2;
            dy *= invSqrt2;
        }

        isMoving = (dx != 0f || dy != 0f);
        if (isMoving) {
            if (Math.abs(dx) > Math.abs(dy)) {
                facing = dx > 0f ? Direction.RIGHT : Direction.LEFT;
            } else {
                facing = dy > 0f ? Direction.UP : Direction.DOWN;
            }
            animStateTime += delta;
        } else {
            animStateTime = 0f;
        }

        float nextX = playerX + dx * PLAYER_SPEED * delta;
        if (canMoveX(nextX, playerY, dx)) {
            playerX = nextX;
        }

        float nextY = playerY + dy * PLAYER_SPEED * delta;
        if (canMoveY(playerX, nextY, dy)) {
            playerY = nextY;
        }

        clampPlayerToMap();
    }

    private void clampPlayerToMap() {
        if (mapWidthWorld > 0f && mapHeightWorld > 0f) {
            playerX = MathUtils.clamp(playerX, 0f, Math.max(0f, mapWidthWorld - PLAYER_SIZE));
            playerY = MathUtils.clamp(playerY, 0f, Math.max(0f, mapHeightWorld - PLAYER_SIZE));
        }
    }

    private void fillPlayerHitboxAt(float x, float y, Rectangle out) {
        out.set(x + HITBOX_OFFSET_X, y + HITBOX_OFFSET_Y, HITBOX_WIDTH, HITBOX_HEIGHT);
    }

    private boolean collidesWithObjects(float x, float y) {
        fillPlayerHitboxAt(x, y, tempHitbox);
        for (WorldObject obj : worldObjects) {
            if (tempHitbox.overlaps(obj.baseCollider)) {
                return true;
            }
        }
        return false;
    }

    private boolean canMoveX(float nextX, float currentY, float dirX) {
        if (dirX == 0f) {
            return true;
        }
        if (collidesWithObjects(nextX, currentY)) {
            return false;
        }

        fillPlayerHitboxAt(nextX, currentY, tempHitbox);
        float edgeX = dirX > 0f
            ? tempHitbox.x + tempHitbox.width + PATH_MARGIN
            : tempHitbox.x - PATH_MARGIN;

        float bottomY = tempHitbox.y;
        float topY = tempHitbox.y + tempHitbox.height;

        return isOnPath(edgeX, bottomY) && isOnPath(edgeX, topY);
    }

    private boolean canMoveY(float currentX, float nextY, float dirY) {
        if (dirY == 0f) {
            return true;
        }
        if (collidesWithObjects(currentX, nextY)) {
            return false;
        }

        fillPlayerHitboxAt(currentX, nextY, tempHitbox);
        float edgeY = dirY > 0f
            ? tempHitbox.y + tempHitbox.height + PATH_MARGIN
            : tempHitbox.y - PATH_MARGIN;

        float leftX = tempHitbox.x;
        float rightX = tempHitbox.x + tempHitbox.width;

        return isOnPath(leftX, edgeY) && isOnPath(rightX, edgeY);
    }

    private boolean isOnPath(float worldX, float worldY) {
        if (pathLayer == null) {
            return false;
        }

        int tx = (int) Math.floor(worldX);
        int ty = (int) Math.floor(worldY);

        if (tx < 0 || ty < 0 || tx >= pathLayer.getWidth() || ty >= pathLayer.getHeight()) {
            return false;
        }

        TiledMapTileLayer.Cell cell = pathLayer.getCell(tx, ty);
        return cell != null && cell.getTile() != null;
    }

    private void updateCamera() {
        OrthographicCamera camera = game.getCamera();
        float targetX = playerX + PLAYER_SIZE * 0.5f;
        float targetY = playerY + PLAYER_SIZE * 0.5f;

        float halfW = Main.WORLD_WIDTH * camera.zoom * 0.5f;
        float halfH = Main.WORLD_HEIGHT * camera.zoom * 0.5f;

        if (mapWidthWorld > halfW * 2f) {
            targetX = MathUtils.clamp(targetX, halfW, mapWidthWorld - halfW);
        } else if (mapWidthWorld > 0f) {
            targetX = mapWidthWorld * 0.5f;
        }

        if (mapHeightWorld > halfH * 2f) {
            targetY = MathUtils.clamp(targetY, halfH, mapHeightWorld - halfH);
        } else if (mapHeightWorld > 0f) {
            targetY = mapHeightWorld * 0.5f;
        }

        camera.position.set(targetX, targetY, 0f);
        camera.update();
    }

    @Override
    public void dispose() {
        if (mapRenderer != null) {
            mapRenderer.dispose();
            mapRenderer = null;
        }
        if (shapeRenderer != null) {
            shapeRenderer.dispose();
            shapeRenderer = null;
        }
        if (spriteSheet != null && game.getAssetService() != null) {
            game.getAssetService().unload(ASTRONAUT_TEXTURE_PATH);
            spriteSheet = null;
        }
        if (map != null && game.getAssetService() != null) {
            game.getAssetService().unload(MAP_PATH);
            map = null;
        }
        game.getCamera().zoom = previousZoom;
    }
}
