package com.drhowdydoo.appinfo.glide;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;

import com.bumptech.glide.load.Options;
import com.bumptech.glide.load.model.ModelLoader;
import com.bumptech.glide.load.model.ModelLoaderFactory;
import com.bumptech.glide.load.model.MultiModelLoaderFactory;
import com.bumptech.glide.signature.ObjectKey;

public class ApkIconModelLoader implements ModelLoader<ApkIconModel, Bitmap> {

    private final Context appContext;

    public ApkIconModelLoader(Context context) {
        this.appContext = context.getApplicationContext();
    }

    @NonNull
    @Override
    public LoadData<Bitmap> buildLoadData(@NonNull ApkIconModel model, int width, int height, @NonNull Options options) {
        return new LoadData<>(new ObjectKey(model), new ApkIconDataFetcher(appContext, model, width, height));
    }

    @Override
    public boolean handles(@NonNull ApkIconModel model) {
        return true;
    }

    public static final class Factory implements ModelLoaderFactory<ApkIconModel, Bitmap> {
        private final Context appContext;

        public Factory(Context context) {
            this.appContext = context.getApplicationContext();
        }

        @NonNull
        @Override
        public ModelLoader<ApkIconModel, Bitmap> build(@NonNull MultiModelLoaderFactory multiFactory) {
            return new ApkIconModelLoader(appContext);
        }

        @Override
        public void teardown() {
            // No-op
        }
    }
}