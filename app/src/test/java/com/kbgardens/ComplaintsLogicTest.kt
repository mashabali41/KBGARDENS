package com.kbgardens

import com.kbgardens.data.model.Complaint
import com.kbgardens.ui.complaints.AdminComplaintsUiState
import com.kbgardens.ui.complaints.AdminComplaintsViewModel
import com.kbgardens.ui.complaints.ComplaintTriageHelper
import com.kbgardens.ui.complaints.ComplaintTriageSuggestion
import com.kbgardens.ui.complaints.ComplaintVisionAnalysis
import com.kbgardens.ui.complaints.ComplaintVisionClient
import com.kbgardens.ui.complaints.ResidentComplaintsUiState
import com.kbgardens.ui.complaints.ResidentComplaintsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for complaint validation, filtering, admin update rules, and status history entries.
 */
class ComplaintsLogicTest {

    private val c1 = Complaint(
        "c1", "st1_p1", "St#1", "1", "u1", "Ali",
        Complaint.CATEGORY_WATER, "Water", "Low water pressure since morning",
        null, Complaint.STATUS_OPEN, "",
        listOf(Complaint.StatusHistoryEntry(Complaint.STATUS_OPEN, "Submitted", "u1", "Ali", 100L)),
        100L, 100L
    )

    private val c2 = Complaint(
        "c2", "st4_p2", "St#4", "2", "u2", "Sana",
        Complaint.CATEGORY_SECURITY, "Security", "Street light near gate is flickering",
        null, Complaint.STATUS_IN_PROGRESS, "Electrician dispatched",
        listOf(
            Complaint.StatusHistoryEntry(Complaint.STATUS_OPEN, "Submitted", "u2", "Sana", 200L),
            Complaint.StatusHistoryEntry(Complaint.STATUS_IN_PROGRESS, "Electrician dispatched", "a1", "Admin", 300L)
        ),
        200L, 300L
    )

    @Test
    fun validateDescription_requiresAtLeastTenChars() {
        assertNotNull(ResidentComplaintsViewModel.validateDescription("too short"))
        assertNull(ResidentComplaintsViewModel.validateDescription("Water supply has been off since 8 AM"))
    }

    @Test
    fun residentAndAdminFilters_filterCorrectly() {
        val list = listOf(c1, c2)
        assertEquals(2, ResidentComplaintsViewModel.filterComplaintsByStatus(list, ResidentComplaintsUiState.FILTER_ALL).size)
        assertEquals(listOf(c1), ResidentComplaintsViewModel.filterComplaintsByStatus(list, Complaint.STATUS_OPEN))

        assertEquals(
            listOf(c2),
            AdminComplaintsViewModel.filterComplaints(
                list,
                statusFilter = Complaint.STATUS_IN_PROGRESS,
                categoryFilter = Complaint.CATEGORY_SECURITY,
                streetFilter = "St#4"
            )
        )
        assertEquals(
            list,
            AdminComplaintsViewModel.filterComplaints(
                list,
                AdminComplaintsUiState.FILTER_ALL,
                AdminComplaintsUiState.FILTER_ALL,
                AdminComplaintsUiState.FILTER_ALL
            )
        )
    }

    @Test
    fun validateAdminUpdate_enforcesMeaningfulChangeAndResolutionNote() {
        assertNotNull(
            AdminComplaintsViewModel.validateAdminUpdate(
                originalStatus = Complaint.STATUS_OPEN,
                originalReply = "",
                newStatus = Complaint.STATUS_OPEN,
                newReply = ""
            )
        )
        assertNotNull(
            AdminComplaintsViewModel.validateAdminUpdate(
                originalStatus = Complaint.STATUS_IN_PROGRESS,
                originalReply = "Checking",
                newStatus = Complaint.STATUS_RESOLVED,
                newReply = ""
            )
        )
        assertNull(
            AdminComplaintsViewModel.validateAdminUpdate(
                originalStatus = Complaint.STATUS_OPEN,
                originalReply = "",
                newStatus = Complaint.STATUS_RESOLVED,
                newReply = "Valve replaced and supply restored."
            )
        )
    }

    @Test
    fun visionClient_normalizesAndValidatesUrls() {
        assertEquals(
            "http://10.0.2.2:8000",
            ComplaintVisionClient.normalizeBaseUrl("http://10.0.2.2:8000/api/v1/complaints/analyze-photo/")
        )
        assertEquals(
            "https://kb-vision.onrender.com",
            ComplaintVisionClient.normalizeBaseUrl("https://kb-vision.onrender.com/health")
        )
        assertTrue(ComplaintVisionClient.isValidServerUrl("http://10.0.2.2:8000"))
        assertTrue(ComplaintVisionClient.isValidServerUrl("http://192.168.1.25:8000"))
        assertTrue(ComplaintVisionClient.isValidServerUrl("http://172.16.4.12:8000"))
        assertTrue(ComplaintVisionClient.isValidServerUrl("http://kb-vision.local:8000"))
        assertTrue(ComplaintVisionClient.isValidServerUrl("https://kb-vision.onrender.com"))
        assertFalse(ComplaintVisionClient.isValidServerUrl("http://example.com"))
    }

    @Test
    fun visionClient_parsesYoloResponseAndBuildsTriageSuggestion() {
        val json = """
            {
              "modelName": "yolo11n.pt",
              "imageWidth": 800,
              "imageHeight": 600,
              "inferenceMs": 38.4,
              "detections": [
                {
                  "classId": 0,
                  "className": "pothole",
                  "displayLabel": "Pothole",
                  "confidence": 0.89,
                  "category": "ROAD",
                  "urgency": "MEDIUM",
                  "guidanceTip": "Capture nearby street marker.",
                  "normalizedBbox": [0.1, 0.2, 0.5, 0.6]
                }
              ],
              "suggestedCategory": "ROAD",
              "suggestedUrgency": "MEDIUM",
              "summary": "YOLO detected Pothole (89%).",
              "guidanceTip": "Capture nearby street marker."
            }
        """.trimIndent()

        val analysis = ComplaintVisionClient.parseVisionAnalysis(json)
        assertEquals("yolo11n.pt", analysis.modelName)
        assertEquals(1, analysis.detections.size)
        assertEquals(89, analysis.detections.first().confidencePercent)
        assertEquals(listOf(0.1f, 0.2f, 0.5f, 0.6f), analysis.detections.first().normalizedBbox)

        val triage = analysis.toTriageSuggestion()
        assertNotNull(triage)
        assertEquals(Complaint.CATEGORY_ROAD, triage!!.suggestedCategory)
        assertEquals(Complaint.URGENCY_MEDIUM, triage.suggestedUrgency)
        assertEquals(ComplaintVisionAnalysis.SOURCE_YOLO, triage.source)
    }

    @Test
    fun triageHelper_parsesGeminiPhotoVisionFallbackResponse() {
        val raw = """
            ```json
            {
              "category": "WATER",
              "urgency": "HIGH",
              "issueLabel": "Water Pipe Leak",
              "summary": "Water is leaking steadily from a joint near the boundary wall.",
              "guidanceTip": "Shut off the plot valve if safe before plumbers arrive."
            }
            ```
        """.trimIndent()

        val analysis = ComplaintTriageHelper.parsePhotoVisionResponse(raw, inferenceMs = 420.0)
        assertTrue(analysis.isGeminiFallback)
        assertEquals(ComplaintVisionAnalysis.MODEL_GEMINI_VISION, analysis.modelName)
        assertEquals(1, analysis.detections.size)
        assertEquals("Water Pipe Leak", analysis.detections.first().displayLabel)

        val triage = analysis.toTriageSuggestion()
        assertNotNull(triage)
        assertEquals(Complaint.CATEGORY_WATER, triage!!.suggestedCategory)
        assertEquals(Complaint.URGENCY_HIGH, triage.suggestedUrgency)
        assertEquals(ComplaintTriageSuggestion.SOURCE_GEMINI, triage.source)
    }

    @Test
    fun triageHelper_parsesOnDeviceOcrFallbackAndCombinedDiagnostics() {
        assertNull(ComplaintTriageHelper.parseOcrPhotoAnalysis("abc", inferenceMs = 10.0))

        val ocrAnalysis = ComplaintTriageHelper.parseOcrPhotoAnalysis(
            rawText = "Sui Gas meter leak notice outside Plot 4 Street 2",
            inferenceMs = 45.0
        )
        assertNotNull(ocrAnalysis)
        assertTrue(ocrAnalysis!!.isOnDeviceOcrFallback)
        assertEquals(Complaint.CATEGORY_GAS, ocrAnalysis.suggestedCategory)
        val ocrTriage = ocrAnalysis.toTriageSuggestion()
        assertNotNull(ocrTriage)
        assertEquals(ComplaintTriageSuggestion.SOURCE_ON_DEVICE, ocrTriage!!.source)

        val err = ResidentComplaintsViewModel.buildCombinedVisionFailureMessage(
            attemptedUrl = "http://172.16.10.186:8000",
            yoloError = IllegalStateException("Failed to connect"),
            geminiError = IllegalStateException("Permission denied on the service.")
        )
        assertTrue(err.contains("http://172.16.10.186:8000"))
        assertTrue(err.contains("Firebase Console"))
        assertTrue(err.contains("You can still submit your complaint normally."))
    }
}
