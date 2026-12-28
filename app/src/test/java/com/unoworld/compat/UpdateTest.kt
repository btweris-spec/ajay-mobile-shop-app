package com.unoworld.compat

import android.content.pm.PackageInstaller
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CancellationException

class UpdateTest {
    private val next = UpdateManifest("3.6.1", 41, RELEASE_URL, available = true)
    private val link = "https://github.com/btweris-spec/ajay-mobile-shop-app/releases/download/latest/Combo-Solution-3.6.1.apk"
    private val asset = "https://release-assets.githubusercontent.com/test.apk?file=Combo"

    @Test fun releaseIdentity() {
        fun matches(version: Long = 41, name: String = "3.6.1", id: String = "com.unoworld.compat",
                    sign: Set<String> = setOf("current"), expected: UpdateManifest = next) =
            releaseMatches(expected,40,"com.unoworld.compat",setOf("current"),id,version,name,sign)
        assertTrue(matches())
        assertFalse(matches(version=39))
        assertFalse(matches(name="3.6.2"))
        assertFalse(matches(id="other.app"))
        assertFalse(matches(sign=setOf("different")))
        assertFalse(matches(sign=emptySet()))
        assertFalse(matches(expected=next.copy(available=false)))
        assertFalse(validRelease(next,41))
        assertFalse(validRelease(next.copy(apkUrl=link),40))
        assertFalse(validRelease(next.copy(sha256="not-a-hash"),40))
    }

    @Test fun onlyExpectedHttpsRedirects() {
        for (url in listOf(RELEASE_URL,link,asset)) assertTrue(trustedRelease(url.toHttpUrl()))
        for (url in listOf("http://rajmobile.shop/api/app/latest","https://other.test/file.apk",
            "https://rajmobile.shop.other.test/api/app/latest","https://rajmobile.shop:444/api/app/latest",
            "https://github.com/someone/else/releases/download/latest/combo.apk","https://rajmobile.shop/admin"))
            assertFalse(trustedRelease(url.toHttpUrl()))
    }

    @Test fun progressWithAndWithoutContentLength() {
        val input=ByteArray(310_000){(it % 256).toByte()}
        for(length in listOf(input.size.toLong(),-1L)) {
            val out=ByteArrayOutputStream()
            val positions=mutableListOf<Long>()
            copyUpdate(input.inputStream(),out,length){bytes,total ->
                assertEquals(length,total)
                positions.add(bytes)
            }
            assertTrue(positions.size>=2)
            assertEquals(positions.sorted(),positions)
            assertEquals(input.size.toLong(),positions.last())
            assertArrayEquals(input,out.toByteArray())
        }
    }

    @Test fun interruptedAndInvalidTransfers() {
        for(length in listOf(-1L,0L,40L,2L,MAX_UPDATE_BYTES+1)) {
            val data=if(length<0) byteArrayOf() else byteArrayOf(1,2,3)
            assertThrows(UpdateProblem::class.java) {
                copyUpdate(data.inputStream(),ByteArrayOutputStream(),length){_,_->}
            }
        }
        assertThrows(CancellationException::class.java) {
            copyUpdate(ByteArray(120000).inputStream(),ByteArrayOutputStream(),120000){_,_->throw CancellationException()}
        }
    }

    @Test fun redirectsAndChecksum() {
        val path=File.createTempFile("release", ".apk")
        try {
            val seen=mutableListOf<String>()
            val client=OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
                val req=chain.request()
                assertEquals("GET",req.method)
                val url=req.url.toString()
                seen.add(url)
                val redirect=mapOf(RELEASE_URL to link,link to asset)[url]
                val res=Response.Builder().request(req).protocol(Protocol.HTTP_1_1).message("Update")
                if(redirect!=null) res.code(302).header("Location",redirect).body("".toResponseBody())
                else res.code(200).body("abc".toResponseBody())
                res.build()
            }.build()
            val digest = downloadRelease(client,path,{}){_,_->}
            assertEquals(listOf(RELEASE_URL,link,asset),seen)
            assertEquals("abc",path.readText())
            val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            assertEquals(expected, digest)
            assertTrue(matchesChecksum(path,expected,digest))
            assertFalse(matchesChecksum(path,"0".repeat(64),digest))
            assertTrue(matchesChecksum(path,expected))
            path.appendText("!")
            assertFalse(matchesChecksum(path,expected))
            assertFalse(matchesChecksum(path,"0".repeat(64)))
        } finally { path.delete() }
    }

    @Test fun rejectsErrorPageOrUnexpectedRedirect() {
        val file=File.createTempFile("release", ".apk")
        try {
            for(status in listOf(404,500,302)) {
                val client=OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status)
                        .message("Error").header("Location","https://other.test/file.apk")
                        .body("not an update".toResponseBody()).build()
                }.build()
                assertThrows(UpdateProblem::class.java) { downloadRelease(client,file,{}){_,_->} }
                assertEquals(0L,file.length())
            }
        } finally { file.delete() }
    }

    @Test fun installerCanRecover() {
        assertTrue(installFailure(PackageInstaller.STATUS_FAILURE_ABORTED).contains("Retry"))
        assertTrue(installFailure(PackageInstaller.STATUS_FAILURE_STORAGE).contains("storage"))
        assertTrue(installFailure(PackageInstaller.STATUS_FAILURE_CONFLICT).contains("signature"))
        assertTrue(installFailure(PackageInstaller.STATUS_FAILURE_BLOCKED).contains("blocked"))
        assertTrue(installFailure(PackageInstaller.STATUS_FAILURE_TIMEOUT).contains("Retry"))
    }

    @Test fun aSlowPhoneMustNotRestartAnActiveInstall() {
        assertEquals(InstallAction.WAIT, installAction(44,43,true,false,true,1500))
        assertEquals(InstallAction.CHECK, installAction(44,43,true,false,false,9000))
        assertEquals(InstallAction.CHECK, installAction(44,43,true,false,false,180000))
        assertEquals(InstallAction.LOST_PROMPT, installAction(44,43,true,false,true,31000))
        assertEquals(InstallAction.CHECK, installAction(44,43,null,true,true,60000))
    }

    @Test fun missingCallbackNeedsRealVersionOrTwoMissingSessionChecks() {
        assertEquals(InstallAction.WAIT, installAction(44,43,false,false,false,1200))
        assertEquals(InstallAction.CLOSED, installAction(44,43,false,true,false,2400))
        assertEquals(InstallAction.FINISHED, installAction(44,44,false,true,false,2400))
        assertEquals(InstallAction.FINISHED, installAction(44,45,null,false,true,200))
        assertEquals(InstallAction.CHECK, installAction(44,null,false,true,false,180000))
        assertEquals(InstallAction.CHECK, installAction(44,43,null,true,false,180000))
        assertNotEquals(InstallAction.FINISHED, installAction(0,43,true,false,false,50))
    }
}
