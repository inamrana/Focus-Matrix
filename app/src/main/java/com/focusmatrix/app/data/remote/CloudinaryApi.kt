package com.focusmatrix.app.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

/**
 * Retrofit interface for Cloudinary's image upload endpoint.
 *
 * POST https://api.cloudinary.com/v1_1/{cloud}/image/upload  (multipart/form-data)
 * Uses an *unsigned* upload preset, so no API secret is shipped inside the app.
 * The returned secure_url is later fetched (GET) by Glide.
 */
interface CloudinaryApi {

    @Multipart
    @POST("v1_1/{cloud}/image/upload")
    suspend fun upload(
        @Path("cloud") cloudName: String,
        @Part file: MultipartBody.Part,
        @Part("upload_preset") uploadPreset: RequestBody,
        @Part("folder") folder: RequestBody
    ): CloudinaryUploadResponse

    companion object {
        const val BASE_URL = "https://api.cloudinary.com/"
    }
}

/** The fields we use from Cloudinary's upload response. */
data class CloudinaryUploadResponse(
    @SerializedName("secure_url") val secureUrl: String?,
    @SerializedName("public_id") val publicId: String?,
    @SerializedName("width") val width: Int?,
    @SerializedName("height") val height: Int?,
    @SerializedName("bytes") val bytes: Long?
)
