package io.github.some_example_name;

import com.badlogic.gdx.assets.AssetManager;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;

public class AssetService {
    private final AssetManager assetManager;
    private final TmxMapLoader mapLoader;

    public AssetService(FileHandleResolver fileHandleResolver) {
        this.mapLoader = new TmxMapLoader(fileHandleResolver);
        this.assetManager = new AssetManager(fileHandleResolver);
        this.assetManager.setLoader(TiledMap.class, this.mapLoader);
    }

    public TiledMap loadMap(String mapPath) {
        if (!assetManager.isLoaded(mapPath, TiledMap.class)) {
            assetManager.load(mapPath, TiledMap.class);
            assetManager.finishLoadingAsset(mapPath);
        }
        return assetManager.get(mapPath, TiledMap.class);
    }

    public Texture loadTexture(String texturePath) {
        if (!assetManager.isLoaded(texturePath, Texture.class)) {
            assetManager.load(texturePath, Texture.class);
            assetManager.finishLoadingAsset(texturePath);
        }
        return assetManager.get(texturePath, Texture.class);
    }

    public boolean isLoaded(String fileName) {
        return assetManager.isLoaded(fileName);
    }

    public boolean contains(String fileName) {
        return assetManager.contains(fileName);
    }

    public void unload(String fileName) {
        if (assetManager.isLoaded(fileName)) {
            assetManager.unload(fileName);
        }
    }

    public void dispose() {
        assetManager.dispose();
    }
}
