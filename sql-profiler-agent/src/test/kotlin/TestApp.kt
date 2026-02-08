fun main() {
    Class.forName("org.h2.Driver") // Load driver explicitly
    val url = "jdbc:h2:mem:testdb"
    val conn = java.sql.DriverManager.getConnection(url)
    println("Connection: $conn")
    conn.close()
}

