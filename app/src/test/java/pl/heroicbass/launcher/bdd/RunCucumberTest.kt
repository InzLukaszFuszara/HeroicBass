package pl.heroicbass.launcher.bdd

import io.cucumber.junit.Cucumber
import io.cucumber.junit.CucumberOptions
import org.junit.runner.RunWith

@RunWith(Cucumber::class)
@CucumberOptions(
    features = ["classpath:features"],
    glue = ["pl.heroicbass.launcher.bdd"],
    plugin = ["pretty", "html:build/reports/cucumber/raport.html", "summary"],
)
class RunCucumberTest
