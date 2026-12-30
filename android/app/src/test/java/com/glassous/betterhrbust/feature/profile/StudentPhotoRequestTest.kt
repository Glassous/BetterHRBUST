package com.glassous.betterhrbust.feature.profile

import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.network.SessionExpiredException
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.data.repository.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class StudentPhotoRequestTest {
    private val ownerA=StudentProfileIdentity("synthetic-A","101",4L)
    private val ownerB=StudentProfileIdentity("synthetic-B","202",5L)
    private val photoPath="loadphoto_added.jsdo?primary=userid&kind=student&userid=synthetic"
    private val a=PersonalInfo(studentNumber=ownerA.username, photoUrl=photoPath)
    private val b=PersonalInfo(studentNumber=ownerB.username, photoUrl=photoPath)
    private val bytes=byteArrayOf(1,2,3)
    private fun profileHtml(name:String, path:String=photoPath)=
        """<table class="form"><tr><th>用户名</th><td>$name</td></tr></table><img src="$path">"""

    @Test fun cachedProfileFromAnotherAccountCannotRequestAnyPrivatePhoto() = runBlocking {
        var requested=0
        val result=studentPhotoRequest(ownerA,b,{}, { requested++; error("unexpected profile request") },
            { requested++; bytes }).toList()
        assertEquals(0,requested)
        assertTrue(result.last() is Resource.Error)
        assertFalse(ownerA.owns(b))
        assertTrue(ownerA.owns(a))
    }

    @Test fun actualCachedPhotoPathDoesNotRefetchProfileAndReturnsBytes() = runBlocking {
        var profileRequests=0
        val result=studentPhotoRequest(ownerA,a,{}, { profileRequests++; "" }, {
            assertEquals(photoPath,it);bytes
        }).toList()
        assertEquals(0,profileRequests)
        assertSame(Resource.Loading,result.first())
        assertArrayEquals(bytes,(result.last() as Resource.Success).data)
    }

    @Test fun fallbackMustVerifyActualPersonalInfoOwnerBeforeFetchingImage() = runBlocking {
        var imageRequests=0
        val wrong=studentPhotoRequest(ownerA,a.copy(photoUrl=""),{}, { profileHtml(ownerB.username) },
            { imageRequests++;bytes }).toList()
        assertTrue(wrong.last() is Resource.Error)
        assertEquals(0,imageRequests)
        val right=studentPhotoRequest(ownerA,a.copy(photoUrl=""),{}, { profileHtml(ownerA.username) },
            { imageRequests++;assertEquals(photoPath,it);bytes }).toList()
        assertEquals(1,imageRequests)
        assertArrayEquals(bytes,(right.last() as Resource.Success).data)
    }

    @Test fun missingAndNonPhotoEndpointsDoNotTriggerByteRequest() = runBlocking {
        for(path in listOf("", "other.jsdo?x=loadphoto_added.jsdo", "file:///loadphoto_added.jsdo",
            "https://x:secret@example.invalid/loadphoto_added.jsdo", "loadphoto_added.jsdo#fragment")) {
            var calls=0
            val result=studentPhotoRequest(ownerA,a.copy(photoUrl=path),{}, {profileHtml(ownerA.username,"")},
                {calls++;bytes}).toList()
            assertEquals(0,calls)
            assertTrue(result.last() is Resource.Error)
        }
        assertTrue(isStudentPhotoEndpoint("/academic/loadphoto_added.jsdo?synthetic=1"))
        assertTrue(isStudentPhotoEndpoint("showStudentImage.jsp"))
    }

    @Test fun realBundledProfilePhotoPathIsRecognizedWithoutPrintingOrFetchingIt() {
        val input=requireNotNull(javaClass.getResourceAsStream("/fixtures/0015-student.myInfo.html"))
        val profile=AcademicParsers.parsePersonalInfo(input.bufferedReader().use { it.readText() })
        assertTrue(profile.studentNumber.isNotBlank())
        assertTrue(profile.photoUrl.isNotBlank())
        assertTrue("生产解析的实际证件照字段应通过endpoint识别",isStudentPhotoEndpoint(profile.photoUrl))
    }

    @Test fun oldLoginRejectedBeforeLoadingOrNetwork() = runBlocking {
        var calls=0
        val results=mutableListOf<Resource<ByteArray>>()
        val error=runCatching {
            studentPhotoRequest(ownerA,a,{throw AccountSwitchedException()}, {calls++;""}, {calls++;bytes})
                .collect { results.add(it) }
        }.exceptionOrNull()
        assertTrue(error is AccountSwitchedException)
        assertEquals(0,calls)
        assertTrue(results.isEmpty())
    }

    @Test fun delayedSuccessOrNetworkErrorCannotReachAnotherLogin() = runBlocking {
        withTimeout(2_000) {
            for(error in listOf(false,true)) {
                var active=ownerA
                val entered=CompletableDeferred<Unit>()
                val release=CompletableDeferred<Unit>()
                val results=mutableListOf<Resource<ByteArray>>()
                val request=async {
                    runCatching {
                        studentPhotoRequest(ownerA,a,{
                            if(active!=ownerA) throw AccountSwitchedException()
                        }, {error("cached URL")}, {
                            entered.complete(Unit)
                            release.await()
                            if(error) throw IllegalStateException("late network failure")
                            bytes
                        }).collect { results.add(it) }
                    }.exceptionOrNull()
                }
                entered.await()
                active=if(error) ownerA.copy(loginAt=7L) else ownerB
                release.complete(Unit)
                assertTrue(request.await() is AccountSwitchedException)
                assertEquals(listOf(Resource.Loading),results)
            }
        }
    }

    @Test fun switchAfterFallbackProfilePreventsTheNextPrivateRequest() = runBlocking {
        var active=ownerA
        var calls=0
        val error=runCatching {
            studentPhotoRequest(ownerA,a.copy(photoUrl=""),{
                if(active!=ownerA) throw AccountSwitchedException()
            }, { active=ownerB; profileHtml(ownerA.username) }, {calls++;bytes}).toList()
        }.exceptionOrNull()
        assertTrue(error is AccountSwitchedException)
        assertEquals(0,calls)
    }

    @Test fun cancellationNeverTurnsIntoVisiblePhotoError() = runBlocking {
        val entered=CompletableDeferred<Unit>()
        val results=mutableListOf<Resource<ByteArray>>()
        val job=launch {
            studentPhotoRequest(ownerA,a,{}, {""}, {
                entered.complete(Unit)
                throw CancellationException("page left")
            }).collect { results.add(it) }
        }
        entered.await()
        job.cancelAndJoin()
        assertEquals(listOf(Resource.Loading),results)
    }

    @Test fun transportArgumentErrorsDoNotExposePrivateUrlInVisibleMessage() = runBlocking {
        val secret = "private-photo-identifier"
        val result = studentPhotoRequest(ownerA, a, {}, { "" }, {
            throw IllegalArgumentException("Malformed URL: $secret")
        }).toList()
        val failure = result.last() as Resource.Error
        assertFalse(failure.message.contains(secret))
        assertEquals("证件照暂未取得，请稍后重试", failure.message)
    }

    @Test fun responseSizeAndDecodeDimensionsAreBounded() = runBlocking {
        for(body in listOf(ByteArray(0),ByteArray(MaxStudentPhotoBytes+1))) {
            val result=studentPhotoRequest(ownerA,a,{}, {""}, {body}).toList()
            assertTrue(result.last() is Resource.Error)
        }
        assertEquals(1,studentPhotoSampleSize(320,200))
        assertEquals(2,studentPhotoSampleSize(1024,800))
        assertEquals(4,studentPhotoSampleSize(1300,1000))
        assertNull(studentPhotoSampleSize(0,512))
        assertNull(studentPhotoSampleSize(512,-1))
        val sample=studentPhotoSampleSize(Int.MAX_VALUE,2000)!!
        assertTrue((Int.MAX_VALUE.toLong()+sample-1)/sample<=512)
    }
}
