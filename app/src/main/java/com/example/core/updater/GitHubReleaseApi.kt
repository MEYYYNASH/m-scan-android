package com.example.core.updater

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path
import retrofit2.http.Streaming
import retrofit2.http.Url

interface GitHubReleaseApi {

    @Headers(
        "Accept: application/vnd.github+json",
        "X-GitHub-Api-Version: 2022-11-28",
        "User-Agent: M-Scan-Android-Updater"
    )
    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun getLatestRelease(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<GitHubReleaseDto>

    @Headers(
        "Accept: application/vnd.github+json",
        "X-GitHub-Api-Version: 2022-11-28",
        "User-Agent: M-Scan-Android-Updater"
    )
    @GET("repos/{owner}/{repo}/releases")
    suspend fun getReleases(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<List<GitHubReleaseDto>>

    @Headers("User-Agent: M-Scan-Android-Updater")
    @GET
    suspend fun downloadTextAsset(@Url url: String): Response<ResponseBody>

    @Headers("User-Agent: M-Scan-Android-Updater")
    @Streaming
    @GET
    suspend fun downloadBinaryAsset(@Url url: String): Response<ResponseBody>
}
