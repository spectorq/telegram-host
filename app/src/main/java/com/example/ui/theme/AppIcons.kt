package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object AppIcons {
    private fun icon(name: String, vararg paths: String): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        val fill = SolidColor(Color.Black)
        for (path in paths) {
            builder.addPath(pathData = addPathNodes(path), fill = fill)
        }
        return builder.build()
    }

    val Home: ImageVector by lazy {
        icon("Home", "M10,20v-6h4v6h5v-8h3L12,3L2,12h3v8Z")
    }

    val Folder: ImageVector by lazy {
        icon("Folder", "M10,4H4c-1.1,0,-1.99,0.9,-1.99,2L2,18c0,1.1,0.9,2,2,2h16c1.1,0,2,-0.9,2,-2V8c0,-1.1,-0.9,-2,-2,-2h-8l-2,-2Z")
    }

    val FolderOutlined: ImageVector by lazy {
        icon("FolderOutlined", "M20,6h-8l-2,-2H4C2.9,4,2.01,4.9,2.01,6L2,18c0,1.1,0.9,2,2,2h16c1.1,0,2,-0.9,2,-2V8c0,-1.1,-0.9,-2,-2,-2ZM20,18H4V8h16v10Z")
    }

    val Terminal: ImageVector by lazy {
        icon(
            "Terminal",
            "M20,4H4C2.89,4,2,4.9,2,6v12c0,1.1,0.89,2,2,2h16c1.1,0,2,-0.9,2,-2V6C22,4.9,21.1,4,20,4ZM20,18H4V8h16V18ZM12,17h6v-2h-6V17ZM7.5,17l4,-4l-4,-4l-1.41,1.41L8.67,13l-2.59,2.59L7.5,17Z"
        )
    }

    val BarChart: ImageVector by lazy {
        icon(
            "BarChart",
            "M5,9.2h3V19H5V9.2ZM10.6,5h2.8v14h-2.8V5ZM16.2,13H19v6h-2.8V13Z"
        )
    }

    val Settings: ImageVector by lazy {
        icon(
            "Settings",
            "M19.14,12.94c0.04,-0.3,0.06,-0.61,0.06,-0.94c0,-0.32,-0.02,-0.64,-0.07,-0.94l2.03,-1.58c0.18,-0.14,0.23,-0.41,0.12,-0.61l-1.92,-3.32c-0.12,-0.22,-0.37,-0.29,-0.59,-0.22l-2.39,0.96c-0.5,-0.38,-1.03,-0.7,-1.62,-0.94L14.4,2.81c-0.04,-0.24,-0.24,-0.41,-0.48,-0.41h-3.84c-0.24,0,-0.43,0.17,-0.47,0.41L9.25,5.35C8.66,5.59,8.12,5.92,7.63,6.29L5.24,5.33c-0.22,-0.08,-0.47,0,-0.59,0.22L2.74,8.87C2.62,9.08,2.66,9.34,2.86,9.48l2.03,1.58C4.84,11.36,4.8,11.69,4.8,12s0.02,0.64,0.07,0.94l-2.03,1.58c-0.18,0.14,-0.23,0.41,-0.12,0.61l1.92,3.32c0.12,0.22,0.37,0.29,0.59,0.22l2.39,-0.96c0.5,0.38,1.03,0.7,1.62,0.94l0.36,2.54c0.05,0.24,0.24,0.41,0.48,0.41h3.84c0.24,0,0.44,-0.17,0.47,-0.41l0.36,-2.54c0.59,-0.24,1.13,-0.56,1.62,-0.94l2.39,0.96c0.22,0.08,0.47,0,0.59,-0.22l1.92,-3.32c0.12,-0.22,0.07,-0.47,-0.12,-0.61L19.14,12.94ZM12,15.6c-1.98,0,-3.6,-1.62,-3.6,-3.6s1.62,-3.6,3.6,-3.6s3.6,1.62,3.6,3.6S13.98,15.6,12,15.6Z"
        )
    }

    val Notifications: ImageVector by lazy {
        icon(
            "Notifications",
            "M12,22c1.1,0,2,-0.9,2,-2h-4C10,21.1,10.89,22,12,22ZM18,16v-5c0,-3.07,-1.64,-5.64,-4.5,-6.32V4c0,-0.83,-0.67,-1.5,-1.5,-1.5s-1.5,0.67,-1.5,1.5v0.68C7.63,5.36,6,7.92,6,11v5l-2,2v1h16v-1L18,16Z"
        )
    }

    val PlayArrow: ImageVector by lazy {
        icon("PlayArrow", "M8,5v14l11,-7L8,5Z")
    }

    val Stop: ImageVector by lazy {
        icon("Stop", "M6,6h12v12H6V6Z")
    }

    val TelegramPlane: ImageVector by lazy {
        icon(
            "TelegramPlane",
            "M20.665,3.717l-17.73,6.837c-1.21,0.486,-1.203,1.161,-0.222,1.462l4.552,1.42l10.532,-6.645c0.498,-0.303,0.953,-0.14,0.579,0.192l-8.533,7.701l-0.314,4.692c0.46,0,0.663,-0.211,0.921,-0.46l2.211,-2.15l4.599,3.397c0.848,0.467,1.457,0.227,1.668,-0.785l3.019,-14.228c0.309,-1.239,-0.473,-1.8,-1.282,-1.434Z"
        )
    }

    val CpuChip: ImageVector by lazy {
        icon(
            "CpuChip",
            "M15,9H9v6h6V9ZM13,13h-2v-2h2V13ZM21,11V9h-2V7c0,-1.1,-0.9,-2,-2,-2h-2V3h-2v2h-2V3H9v2H7C5.9,5,5,5.9,5,7v2H3v2h2v2H3v2h2v2c0,1.1,0.9,2,2,2h2v2h2v-2h2v2h2v-2h2c1.1,0,2,-0.9,2,-2v-2h2v-2h-2v-2H21ZM17,17H7V7h10V17Z"
        )
    }

    val MemoryRam: ImageVector by lazy {
        icon(
            "MemoryRam",
            "M2,7v10c0,1.1,0.9,2,2,2h16c1.1,0,2,-0.9,2,-2V7c0,-1.1,-0.9,-2,-2,-2H4C2.9,5,2,5.9,2,7ZM6,9h2v6H6V9ZM11,9h2v6h-2V9ZM16,9h2v6h-2V9Z"
        )
    }

    val TrafficCloud: ImageVector by lazy {
        icon(
            "TrafficCloud",
            "M19.35,10.04C18.67,6.59,15.64,4,12,4C9.11,4,6.6,5.64,5.35,8.04C2.34,8.36,0,10.91,0,14c0,3.31,2.69,6,6,6h13c2.76,0,5,-2.24,5,-5C24,12.36,21.95,10.22,19.35,10.04ZM14,13v4h-4v-4H7l5,-5l5,5H14Z"
        )
    }

    val StorageStack: ImageVector by lazy {
        icon(
            "StorageStack",
            "M2,20h20v-4H2V20ZM4,17h2v2H4V17ZM2,4v4h20V4H2ZM6,7H4V5h2V7ZM2,14h20v-4H2V14ZM4,11h2v2H4V11Z"
        )
    }

    val SparkGemini: ImageVector by lazy {
        icon(
            "SparkGemini",
            "M12,2C12.7,7.1,16.9,11.3,22,12c-5.1,0.7,-9.3,4.9,-10,10c-0.7,-5.1,-4.9,-9.3,-10,-10C7.1,11.3,11.3,7.1,12,2Z"
        )
    }

    val Schedule: ImageVector by lazy {
        icon(
            "Schedule",
            "M11.99,2C6.47,2,2,6.48,2,12s4.47,10,9.99,10C17.52,22,22,17.52,22,12S17.52,2,11.99,2ZM12,20c-4.42,0,-8,-3.58,-8,-8s3.58,-8,8,-8s8,3.58,8,8S16.42,20,12,20ZM12.5,7H11v6l5.25,3.15l0.75,-1.23l-4.5,-2.67V7Z"
        )
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight", "M10,6L8.59,7.41L13.17,12l-4.58,4.59L10,18l6,-6L10,6Z")
    }

    val Refresh: ImageVector by lazy {
        icon(
            "Refresh",
            "M17.65,6.35C16.2,4.9,14.21,4,12,4c-4.42,0,-7.99,3.58,-7.99,8s3.57,8,7.99,8c3.73,0,6.84,-2.55,7.73,-6h-2.08c-0.82,2.33,-3.04,4,-5.65,4c-3.31,0,-6,-2.69,-6,-6s2.69,-6,6,-6c1.66,0,3.14,0.69,4.22,1.78L13,11h7V4L17.65,6.35Z"
        )
    }

    val DownloadZip: ImageVector by lazy {
        icon(
            "DownloadZip",
            "M19,9h-4V3H9v6H5l7,7L19,9ZM5,18v2h14v-2H5Z"
        )
    }

    val UploadZip: ImageVector by lazy {
        icon(
            "UploadZip",
            "M9,16h6v-6h4l-7,-7l-7,7h4V16ZM5,18h14v2H5V18Z"
        )
    }

    val ContentCopy: ImageVector by lazy {
        icon(
            "ContentCopy",
            "M16,1H4C2.9,1,2,1.9,2,3v14h2V3h12V1ZM19,5H8C6.9,5,6,5.9,6,7v14c0,1.1,0.9,2,2,2h11c1.1,0,2,-0.9,2,-2V7C21,5.9,20.1,5,19,5ZM19,21H8V7h11V21Z"
        )
    }

    val Delete: ImageVector by lazy {
        icon(
            "Delete",
            "M6,19c0,1.1,0.9,2,2,2h8c1.1,0,2,-0.9,2,-2V7H6V19ZM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4Z"
        )
    }

    val Add: ImageVector by lazy {
        icon("Add", "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6V13Z")
    }

    val Check: ImageVector by lazy {
        icon("Check", "M9,16.17L4.83,12l-1.42,1.41L9,19L21,7l-1.41,-1.41L9,16.17Z")
    }

    val Close: ImageVector by lazy {
        icon("Close", "M19,6.41L17.59,5L12,10.59L6.41,5L5,6.41L10.59,12L5,17.59L6.41,19L12,13.41L17.59,19L19,17.59L13.41,12L19,6.41Z")
    }

    val Send: ImageVector by lazy {
        icon("Send", "M2.01,21L23,12L2.01,3L2,10l15,2l-15,2L2.01,21Z")
    }

    val FileCode: ImageVector by lazy {
        icon(
            "FileCode",
            "M14,2H6C4.9,2,4.01,2.9,4.01,4L4,20c0,1.1,0.89,2,1.99,2H18c1.1,0,2,-0.9,2,-2V8L14,2ZM16,18H8v-2h8V18ZM16,14H8v-2h8V14ZM13,9V3.5L18.5,9H13Z"
        )
    }

    val Pause: ImageVector by lazy {
        icon("Pause", "M6,19h4V5H6V19ZM14,5v14h4V5H14Z")
    }

    val PhotoLibrary: ImageVector by lazy {
        icon(
            "PhotoLibrary",
            "M21,19V5c0,-1.1,-0.9,-2,-2,-2H5c-1.1,0,-2,0.9,-2,2v14c0,1.1,0.9,2,2,2h14c1.1,0,2,-0.9,2,-2ZM8.5,13.5l2.5,3.01L14.5,12l4.5,6H5l3.5,-4.5Z"
        )
    }

    val Search: ImageVector by lazy {
        icon(
            "Search",
            "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59,16,11.11,16,9.5C16,5.91,13.09,3,9.5,3S3,5.91,3,9.5S5.91,16,9.5,16c1.61,0,3.09,-0.59,4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19L15.5,14ZM9.5,14C7.01,14,5,11.99,5,9.5S7.01,5,9.5,5S14,7.01,14,9.5S11.99,14,9.5,14Z"
        )
    }
}
