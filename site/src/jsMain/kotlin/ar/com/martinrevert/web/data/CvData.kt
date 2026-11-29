package ar.com.martinrevert.web.data

data class CvExperience(
    val role: String,
    val company: String,
    val period: String,
    val location: String,
    val summary: String,
    val highlights: List<String> = emptyList(),
    val tech: List<String> = emptyList()
)

data class CvEducation(
    val degree: String,
    val institution: String,
    val period: String,
    val details: String = ""
)

data class CvSkillCategory(
    val title: String,
    val skills: List<String>
)

/**
 * Datos estructurados para la sección de Curriculum Vitae.
 * Completá [experiences] y [education] con tu historial de LinkedIn cuando quieras.
 */
object CvData {
    val experiences: List<CvExperience> = emptyList()

    val education: List<CvEducation> = emptyList()

    val skillCategories: List<CvSkillCategory> = listOf(
        CvSkillCategory("Lenguajes & Core", listOf("Kotlin", "Kotlin Multiplatform", "Java 25", "SQL", "TypeScript")),
        CvSkillCategory("Mobile & Web", listOf("Android", "Jetpack Compose", "Kobweb", "HTML5 / CSS3", "SEO técnico")),
        CvSkillCategory("Backend & Cloud", listOf("Ktor", "Spring Boot", "GraalVM", "MariaDB / MySQL", "Docker", "Cloudflare Zero Trust"))
    )
}
