package com.focusmatrix.app.data.remote

import com.focusmatrix.app.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Uploads image files to Cloudinary with Retrofit and returns their public HTTPS URL. */
class ImageUploader(
    private val cloudName: String = BuildConfig.CLOUDINARY_CLOUD_NAME,
    private val uploadPreset: String = BuildConfig.CLOUDINARY_UPLOAD_PRESET,
    private val api: CloudinaryApi = createApi()
) {
    val isConfigured: Boolean get() = cloudName.isNotBlank() && uploadPreset.isNotBlank()

    /**
     * POSTs [file] into [folder] and returns its secure_url.
     * Throws [IOException] for network problems (the sync worker retries later).
     */
    suspend fun upload(file: File, folder: String): String {
        if (!isConfigured) throw NotConfiguredException()
        if (!file.exists()) throw IOException("Image file is missing: ${file.name}")

        val text = "text/plain".toMediaType()
        val part = MultipartBody.Part.createFormData("file", file.name, file.asRequestBody("image/jpeg".toMediaType()))
        val response = try {
            api.upload(cloudName, part, uploadPreset.toRequestBody(text), folder.toRequestBody(text))
        } catch (e: HttpException) {
            // 4xx = our request is wrong (bad preset, file too big); 5xx = Cloudinary problem, worth retrying.
            val body = e.response()?.errorBody()?.string().orEmpty()
            if (e.code() >= 500) throw IOException("Cloudinary error ${e.code()}", e)
            throw UploadRejectedException("Upload rejected (${e.code()}): ${body.take(200)}")
        }
        return response.secureUrl ?: throw IOException("Cloudinary returned no URL")
    }

    class NotConfiguredException :
        IllegalStateException("Photo uploads aren't configured (add cloudinary.cloudName and cloudinary.uploadPreset to local.properties)")

    class UploadRejectedException(message: String) : IllegalStateException(message)

    companion object {
        fun createApi(): CloudinaryApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .apply {
                    if (BuildConfig.DEBUG) {
                        addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC))
                    }
                }
                .build()
            return Retrofit.Builder()
                .baseUrl(CloudinaryApi.BASE_URL)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(CloudinaryApi::class.java)
        }
    }
}
