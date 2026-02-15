// 		╭━━━╮	    ╭╮ ╭━╮╭━╮
// 		┃╭━╮┃	    ┃┃ ┃┃╰╯┃┃
// 		┃┃╱╰╋━┳━━┳━━┫╰━┫╭╮╭╮┣━━╮
// 		┃┃╭━┫╭┫╭╮┃╭╮┃╭╮┃┃┃┃┃┃╭╮┃
// 		┃╰┻━┃┃┃╭╮┃╰╯┃┃┃┃┃┃┃┃┃╭╮┃
// 		╰━━━┻╯╰╯╰┫╭━┻╯╰┻╯╰╯╰┻╯╰╯
// 				 ┃┃
//

plugins {
	id("graphma-build.java-library-conventions")
	id("graphma-build.publishing-conventions")
	id("com.gradleup.shadow") version "8.3.0"
}

dependencies {
	testImplementation(libs.bundles.test)
	implementation(libs.bundles.magma)
}

// Configure the executable JAR for the RDF to Binary converter
tasks.jar {
	manifest {
		attributes(
			"Main-Class" to "inception.RdfToBinaryConverter"
		)
	}
}

// Create a fat/shadow JAR with all dependencies
tasks.shadowJar {
	archiveBaseName.set("graphma-rdf-converter")
	archiveClassifier.set("")
	archiveVersion.set("")
	manifest {
		attributes(
			"Main-Class" to "inception.RdfToBinaryConverter"
		)
	}
}
